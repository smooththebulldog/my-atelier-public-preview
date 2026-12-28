package fr.atelier.mobile;

import android.accounts.Account;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Looper;
import com.google.android.gms.auth.api.identity.AuthorizationClient;
import com.google.android.gms.auth.api.identity.AuthorizationRequest;
import com.google.android.gms.auth.api.identity.AuthorizationResult;
import com.google.android.gms.auth.api.identity.ClearTokenRequest;
import com.google.android.gms.auth.api.identity.Identity;
import com.google.android.gms.common.api.ApiException;
import com.google.android.gms.common.api.Scope;
import com.google.android.gms.tasks.Tasks;
import java.util.ArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;

/** Google consent is displayed only for explicit foreground requests. */
final class DriveGoogleAuth {
    interface Foreground {
        void outcome(String state,DriveMailbox.NativeGet access);
    }
    private final AuthorizationClient client;
    DriveGoogleAuth(Context context) {client=Identity.getAuthorizationClient(context);}
    private static AuthorizationRequest request(Account account) {
        ArrayList<Scope> scopes=new ArrayList<>();
        for(String scope:DriveConsentPolicy.SCOPES)scopes.add(new Scope(scope));
        AuthorizationRequest.Builder b=AuthorizationRequest.builder().setRequestedScopes(scopes);
        if(account!=null)b.setAccount(account);
        return b.build();
    }
    private static String state(AuthorizationResult r){
        return DriveConsentPolicy.state(r.hasResolution(),r.getAccessToken(),r.getGrantedScopes());
    }
    /** Must be called from a Connect button; no OAuth consent from a background worker. */
    void connect(Activity activity,Account account,int requestCode,Foreground callback) {
        client.authorize(request(account)).addOnSuccessListener(activity,result->{
            if(!result.hasResolution()){deliver(result,callback);return;}
            if(activity.isFinishing()||activity.isDestroyed())return;
            try{
                if(result.getPendingIntent()==null){callback.outcome("consentement_google",null);return;}
                activity.startIntentSenderForResult(result.getPendingIntent().getIntentSender(),requestCode,null,0,0,0);
            }catch(Exception e){callback.outcome("ecran_google_indisponible",null);}
        }).addOnFailureListener(activity,error->callback.outcome(failureCode(error),null));
    }
    void consentResult(int code, Intent data,Foreground callback){
        if(data==null){callback.outcome(code==Activity.RESULT_OK?"connexion_google_indisponible":"consentement_annule",null);return;}
        try{
            AuthorizationResult result=client.getAuthorizationResultFromIntent(data);
            if(code==Activity.RESULT_OK)deliver(result,callback);
            else callback.outcome("consentement_annule",null);
        }catch(ApiException|RuntimeException ex){callback.outcome(failureCode(ex),null);}
    }
    private static String failureCode(Throwable error){
        if(error instanceof ApiException){
            int code=((ApiException)error).getStatusCode();
            if(code>0&&code<1000000)return "google_"+code;
        }
        return "connexion_google_indisponible";
    }
    private static void deliver(AuthorizationResult result,Foreground callback){
        String status=state(result);
        if(!"pret".equals(status)){callback.outcome(status,null);return;}
        try{callback.outcome("pret",DriveMailbox.google(result.getAccessToken()));}
        catch(DriveMailbox.Blocked ex){callback.outcome(ex.code,null);}
    }

    /** Dedicated read-only import session. Only an access token rejected with HTTP 401 is
     * removed from the local cache; the account and grants are never revoked. */
    final class EngineSession {
        private final Account account;
        private String token;
        EngineSession(Account account){this.account=account;}
        DriveAck.Writer open(boolean refresh)throws DriveMailbox.Blocked,InterruptedException{
            if(refresh&&token!=null){
                try{Tasks.await(client.clearToken(ClearTokenRequest.builder().setToken(token).build()),12,TimeUnit.SECONDS);}
                catch(TimeoutException e){throw new DriveMailbox.Blocked("connexion_temporaire");}
                catch(ExecutionException e){throw new DriveMailbox.Blocked("connexion_google_indisponible");}
                finally{token=null;}
            }
            AuthorizationResult result=workerResult(account);
            token=result.getAccessToken();
            return DriveMailbox.google(token);
        }
    }
    EngineSession engineSession(Account account){return new EngineSession(account);}
    /** Retrieves a grant only when already authorised; keeps the token in memory. */
    DriveAck.Writer workerClient(Account account)
            throws DriveMailbox.Blocked,InterruptedException {
        return DriveMailbox.google(workerResult(account).getAccessToken());
    }
    private AuthorizationResult workerResult(Account account)throws DriveMailbox.Blocked,InterruptedException {
        // Silent default grant only. The fixed private folder must still be accessible.
        if(Looper.myLooper()==Looper.getMainLooper())throw new IllegalStateException("Réseau interdit sur le thread interface");
        final AuthorizationResult r;
        try{r=Tasks.await(client.authorize(request(account)),12,TimeUnit.SECONDS);}
        catch(TimeoutException e){throw new DriveMailbox.Blocked("connexion_temporaire");}
        catch(ExecutionException e){throw new DriveMailbox.Blocked("connexion_google_indisponible");}
        String status=state(r);
        if(!"pret".equals(status))throw new DriveMailbox.Blocked(status);
        return r;
    }
}
