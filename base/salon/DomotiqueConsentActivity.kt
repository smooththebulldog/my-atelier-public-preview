package fr.atelier.mobile
import com.google.home.PermissionsState
import com.google.home.PermissionsResultStatus
import android.app.Activity
import android.os.Bundle
import android.widget.*
import androidx.activity.ComponentActivity
import kotlinx.coroutines.*

class DomotiqueConsentActivity:ComponentActivity(){
 private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
 private lateinit var status:TextView
 private fun show(code:String,message:String){
  if(isDestroyed||isFinishing)return
  HomeTrace.set(this,"consent",code)
  status.text=message+" · "+code
 }
 private fun failed(t:Throwable)=show(HomeTrace.error(t),"Autorisation Google Home non confirmée")
 override fun onCreate(state:Bundle?){
  super.onCreate(state)
  val box=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(40,64,40,40)}
  setContentView(box)
  status=TextView(this).apply{textSize=18f;box.addView(this)}
  box.addView(Button(this).apply{text="Retour à Domotique";setOnClickListener{finish()}})
  try{
   show("init_pending","Domotique · initialisation Google Home")
   val client=DomotiqueHome.client(this)
   show("register_pending","Préparation du consentement")
   client.registerActivityResultCallerForPermissions(this)
   val button=Button(this).apply{text="Choisir le domicile et les appareils";box.addView(this)}
   fun checkAccess(request:Boolean){
    button.isEnabled=false
    scope.launch{
     try{
      if(request){
       show("request_pending","Consentement Google en cours")
       val reply=withTimeout(180000){client.requestPermissions()}
       if(reply.status==PermissionsResultStatus.CANCELLED){show("cancelled","Consentement annulé");return@launch}
       if(reply.status!=PermissionsResultStatus.SUCCESS){show("request_error","Google n’a pas confirmé le consentement");return@launch}
      }
      show("verify_pending","Vérification de l’autorisation")
      val permission=withTimeout(12000){DomotiqueHome.permission(client)}
      if(permission==PermissionsState.PERMISSIONS_STATE_UNAVAILABLE){show("unavailable","Service Google Home indisponible");return@launch}
      if(permission==PermissionsState.GRANTED){
       show("granted","Accès Google Home confirmé")
       setResult(Activity.RESULT_OK);finish()
      }else show("not_granted","Accès non accordé. Vérifie le compte et le domicile sélectionnés.")
     }catch(e:TimeoutCancellationException){show(if(request && HomeTrace.read(this@DomotiqueConsentActivity,"consent")=="request_pending")"request_timeout" else "verify_timeout","Délai dépassé, accès non confirmé")}
      catch(e:CancellationException){if(isActive)show("cancelled","Autorisation annulée") else throw e}
      catch(e:Exception){failed(e)}
      catch(e:LinkageError){failed(e)}
     finally{if(isActive)button.isEnabled=true}
    }
   }
   button.setOnClickListener{checkAccess(true)}
   if(state!=null)checkAccess(false)
   else show("ready","Domotique · Google Home. Choisis uniquement les appareils à partager.")
  }catch(e:Exception){failed(e)}catch(e:LinkageError){failed(e)}
 }
 override fun onDestroy(){
  if(HomeTrace.read(this,"consent").endsWith("_pending"))HomeTrace.set(this,"consent",if(isChangingConfigurations)"recreated" else "interrupted")
  scope.cancel();super.onDestroy()
 }
}
