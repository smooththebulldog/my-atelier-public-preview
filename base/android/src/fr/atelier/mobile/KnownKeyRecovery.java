package fr.atelier.mobile;

import android.content.Context;
import android.content.SharedPreferences;
import java.security.*;
import java.util.*;
import org.json.JSONObject;

/** Explicitly initiated on-device recovery. The recovery phrase is never persisted. */
final class KnownKeyRecovery {
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("known_keys_v1",0);}
    private static void verifyLocal(KeyStore ks,KnownKeyPolicy.Spec spec)throws Exception{
        if(!ks.isKeyEntry(spec.alias)||!spec.fingerprint.equals(KnownKeyPolicy.fingerprint(ks.getCertificate(spec.alias))))
            throw new GeneralSecurityException();
        KnownKeyPolicy.prove((PrivateKey)ks.getKey(spec.alias,null),ks.getCertificate(spec.alias));
    }
    static JSONObject status(Context c)throws Exception{
        KeyStore ks=ReleaseSigner.androidStore();JSONObject out=new JSONObject();
        for(KnownKeyPolicy.Spec spec:KnownKeyPolicy.SPECS){
            String state="absente";
            if(!spec.active&&MeteoRecipe.ALIAS.equals(spec.alias)&&ks.containsAlias(spec.alias)){try{verifyLocal(ks,spec);state="locale_verifiee";}catch(Exception invalid){state="conflit_local";}}
            else if(!spec.active)state=prefs(c).getBoolean("historical_verified",false)?"archive_historique_verifiee":"archive_historique_non_active";
            else if(ks.containsAlias(spec.alias)){
                try{verifyLocal(ks,spec);state="locale_verifiee";}
                catch(Exception invalid){state="conflit_local";}
            }
            out.put(spec.label,state);
        }
        return out;
    }
    static String restoreAll(Context c,char[] pass,boolean allowBaby)throws Exception{
        if(pass.length<12||pass.length>256)throw new GeneralSecurityException();
        DriveAck.Writer drive=VaultSync.api(c);
        KeyStore ks=ReleaseSigner.androidStore();
        StringBuilder report=new StringBuilder();boolean babyReady=false;
        for(KnownKeyPolicy.Spec spec:KnownKeyPolicy.SPECS){
            String result;
            try{
                if(spec.active&&ks.containsAlias(spec.alias)){
                    verifyLocal(ks,spec);result="déjà présente, vérifiée";
                }else {
                    byte[] sealed=DriveVault.fetch(drive,spec.filename,DriveVault.KEYS);
                    KeyStore.PrivateKeyEntry entry=KnownKeyPolicy.open(sealed,pass,spec);
                    if(!spec.active){
                        prefs(c).edit().putBoolean("historical_verified",true).commit();
                        result="archive historique vérifiée, non activée";
                    }else{
                        // Never overwrite an existing alias, even with a valid backup.
                        if(ks.containsAlias(spec.alias))throw new GeneralSecurityException();
                        ReleaseSigner.store(ks,spec.alias,entry);
                        try{verifyLocal(ks,spec);}
                        catch(Exception invalid){ks.deleteEntry(spec.alias);throw invalid;}
                        result="restaurée dans Android Keystore";
                    }
                }
                if("babyphone-production".equals(spec.alias))babyReady=true;
            }catch(DriveVault.Missing missing){result="sauvegarde absente";}
            catch(DriveMailbox.Blocked denied){result=DriveFeedback.describe(denied.code);}
            catch(Exception invalid){result="restauration refusée · phrase, certificat ou entrée locale à vérifier";}
            report.append(spec.label).append(" : ").append(result).append('\n');
        }
        if(allowBaby&&babyReady){
            try{DrivePullJob.enablePermanent(c,BabyRelease.PROJECT);report.append("My Babyphone : autorisation permanente enregistrée.\n");}
            catch(Exception e){report.append("My Babyphone : clé prête, autorisation non confirmée.\n");}
        }
        report.append("My Auto / My Mirror : recettes dédiées à intégrer. My Weather : signature actuelle à confirmer. Aucune clé créée ou remplacée.");
        return report.toString();
    }
}
