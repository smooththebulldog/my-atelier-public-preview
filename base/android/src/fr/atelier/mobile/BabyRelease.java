package fr.atelier.mobile;

import android.content.Context;
import android.content.pm.*;
import java.security.GeneralSecurityException;

final class BabyRelease {
    static final String PROJECT="babyphone-0944", PKG="fr.mybabyphone.app";
    static final String CERT="C85DA31A688F9091423D7CFD566465672677340341EB0F7624B9559F727D17F7";
    static final String ALIAS="babyphone-production";
    static final int CODE=82;
    static boolean selected(String project,String digest){
        return PROJECT.equals(project)&&OfflineProject.BABY_HASH.equals(digest);
    }
    static void validate(String pkg,long code,String version)throws GeneralSecurityException{
        if(!PKG.equals(pkg)||code!=CODE||!"0.9.44".equals(version))throw new GeneralSecurityException();
    }
    static void installed(Context c)throws Exception{if(installedCode(c)>CODE)throw new GeneralSecurityException();}
    static long installedCode(Context c)throws Exception{
        PackageInfo info;
        try{info=c.getPackageManager().getPackageInfo(PKG,PackageManager.GET_SIGNING_CERTIFICATES);}
        catch(PackageManager.NameNotFoundException absent){return 0;}
        if(info.signingInfo==null)throw new GeneralSecurityException();
        Signature[] certs=info.signingInfo.getApkContentsSigners();
        if(certs.length!=1||!CERT.equalsIgnoreCase(DriveMailbox.sha256(certs[0].toByteArray())))throw new GeneralSecurityException();
        return info.getLongVersionCode();
    }
}
