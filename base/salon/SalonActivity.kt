package fr.atelier.mobile

import android.os.Bundle
import android.content.Intent
import android.net.Uri
import android.widget.*
import androidx.activity.ComponentActivity
import com.google.home.*
import com.google.home.matter.standard.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

class SalonActivity : ComponentActivity() {
 private val scope = CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
 private val prefs by lazy { getSharedPreferences("salon_139", MODE_PRIVATE) }
 private lateinit var client: HomeClient
 private lateinit var status: TextView
 private var operation: Job? = null
 private var awaiting:String?=null
 private fun feedback(heard:Boolean){
  val code=awaiting ?: return
  awaiting=null
  ActivityConsole.command(this,code,if(heard)"home_heard" else "home_not_heard","local")
  report(if(heard)"Effet audio confirmé par toi." else "Aucun effet entendu.")
 }
 private var candidate: String? = null
 private var remoteToggle:CheckBox?=null
 private fun report(s:String) { status.text=s }
 private fun runOne(timeout:Long=20000, action:suspend ()->Unit) {
  if(operation?.isActive==true)return
  operation=scope.launch {
   try { withTimeout(timeout){action()} }
   catch(e:TimeoutCancellationException){report("Délai dépassé · résultat inconnu. Vérifie dans Google Home.")}
   catch(e:CancellationException){throw e}
   catch(e:LinkageError){report("Google Home · SDK incompatible")}
   catch(e:Exception){report("Opération non confirmée · "+e.javaClass.simpleName)}
  }
 }
 private suspend fun target():HomeDevice? {
  val p=client.hasPermissions().first {it!=PermissionsState.PERMISSIONS_STATE_UNINITIALIZED}
  if(p!=PermissionsState.GRANTED){report("Accès Google Home indisponible · vérifie le consentement.");return null}
  val list=client.devices().first().filter {it.name.trim().equals("Enceintes salon",true)}
  val d=list.singleOrNull()
  if(d==null){report("Paire absente ou nom ambigu. Aucune commande.");return null}
  return d
 }
 private fun control(op:String)=runOne {
  awaiting=null
  val event=when(op){"Lecture"->"salon-play";"Pause"->"salon-pause";"+","-"->"salon-level";else->null}
  if(event!=null)ActivityConsole.command(this,event,"pending","local")
  report("Demande locale reçue · contrôle de la cible")
  val d=target()?:return@runOne
  if(!d.has(SpeakerDevice)&&!d.has(com.google.home.google.GoogleSpeakerPairDevice)&&!d.has(com.google.home.google.GoogleSpeakerGroupDevice)){report("Type enceinte non exposé. Utilise Google Home.");return@runOne}
  val id=d.id.toString()
  val kinds=d.types().first()
  val media=kinds.mapNotNull{it.trait(MediaPlayback)}.singleOrNull()
  val level=kinds.mapNotNull{it.trait(LevelControl)}.singleOrNull()
  if(op=="scan"){
   candidate=id
   report("Enceintes salon · identifiant …"+id.takeLast(8)+"\nLecture et pause · "+(if(media==null)"indisponibles" else "trait présent")+"\nVolume · "+(level?.currentLevel?.toString()?:"indisponible")+"\nConfirme uniquement si cette paire est la bonne.")
   return@runOne
  }
  if(op=="bind" && candidate==id){
   prefs.edit().putString("id",id).putBoolean("remote_157",false).apply();candidate=null;remoteToggle?.isChecked=false;report("Paire enregistrée localement. Commandes Firebase à autoriser séparément.");return@runOne
  }
  if(op=="bind" || prefs.getString("id",null)!=id){report("Cible non confirmée. Relance la détection.");return@runOne}
  ensureActiveScope()
  if(event==null)return@runOne
  ActivityConsole.command(this,event,"executing","local")
  try {
  report("Envoi à la paire · $op")
  when(op){
   "Lecture","Pause"->{
    if(media==null){ActivityConsole.command(this,event,"refused","local");report("Commande non exposée par Google Home.");return@runOne}
    val result=if(op=="Lecture") media.play().status else media.pause().status
    ActivityConsole.command(this,event,if(result==MediaPlaybackTrait.StatusEnum.Success)"home_accepted" else "refused","local")
    if(result==MediaPlaybackTrait.StatusEnum.Success)awaiting=event
    report("$op · réponse Google Home · $result\nRésultat audible à confirmer.")
   }
   "+","-"->{
    val cur=level?.currentLevel?.toInt()
    if(level==null||cur==null||cur !in 0..254){ActivityConsole.command(this,event,"refused","local");report("Niveau indisponible. Aucun changement.");return@runOne}
    val next=SalonControlPolicy.next(cur,level.minLevel?.toInt()?:0,level.maxLevel?.toInt()?:254,op=="+")
    if(next==cur || next !in 0..254){ActivityConsole.command(this,event,"refused","local");report("Limite atteinte.");return@runOne}
    val empty=LevelControlTrait.OptionsBitmap(false,false)
    level.moveToLevel(next.toUByte(),null,empty,empty)
    ActivityConsole.command(this,event,"home_accepted","local")
    awaiting=event
    report("Volume demandé · $next (plage SDK : "+(level.minLevel?.toString()?:"non précisée")+"–"+(level.maxLevel?.toString()?:"non précisée")+"). Effet audible à confirmer.")
   }
  }
  } catch(e:Exception){ActivityConsole.command(this,event,"home_unknown","local");throw e}
 }
 private suspend fun ensureActiveScope(){
  currentCoroutineContext().ensureActive()
  check(hasWindowFocus() && !isFinishing)
 }
 override fun onCreate(state:Bundle?){
  super.onCreate(state)
  val box=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(40,64,40,48)}
  setContentView(ScrollView(this).apply{addView(box)})
  fun note(s:String)=TextView(this).apply{text=s;textSize=17f;box.addView(this)}
  fun button(s:String,f:()->Unit){box.addView(Button(this).apply{text=s;isAllCaps=false;setOnClickListener{f()}})}
  note("Google Home · Enceintes salon").textSize=24f
  note("Google peut autoriser plusieurs appareils du foyer. Seule la paire confirmée est commandée. Lecture et pause agissent sur la session de la paire, sans garantie du service musical. Aucun changement de sortie du téléphone.")
  status=note("Accès facultatif · aucune commande automatique.")
  button("Oublier la paire"){operation?.cancel();candidate=null;prefs.edit().clear().apply();remoteToggle?.isChecked=false;report("Paire oubliée. L’accès Google reste distinct.")}
  button("Révoquer chez Google · peut aussi affecter Drive"){
   operation?.cancel();candidate=null;prefs.edit().clear().apply();remoteToggle?.isChecked=false
   startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://myaccount.google.com/connections")))
  }
  note("Nouvelle musique : ouvre YouTube Music et sélectionne Cast vers Enceintes salon. Lecture reprend une session existante ; Google Home ne fournit pas ici le choix du titre.")
  button("Nouvelle session · ouvrir YouTube Music"){
   val launch=packageManager.getLaunchIntentForPackage("com.google.android.apps.youtube.music")
   if(launch==null){report("YouTube Music indisponible sur ce téléphone.")}
   else try{startActivity(launch)}catch(e:Exception){report("Ouverture de YouTube Music non confirmée.")}
  }
  try{
   client=DomotiqueHome.client(this)
  }catch(e:LinkageError){report("Google Home · SDK incompatible");return}catch(e:Exception){report("Google Home indisponible · "+e.javaClass.simpleName);return}
  button("Autoriser avec Google Home"){startActivity(Intent(this,DomotiqueConsentActivity::class.java))}
  button("Détecter Enceintes salon"){candidate=null;control("scan")}
  button("Confirmer cette paire"){control("bind")}
  val remote=CheckBox(this).apply{text="Autoriser les commandes Firebase de la paire du salon";isChecked=prefs.getBoolean("remote_157",false);box.addView(this)}
  remoteToggle=remote
  remote.setOnCheckedChangeListener{_,checked->
   if(checked && prefs.getString("id",null).isNullOrEmpty()){remote.isChecked=false;report("Confirme la paire avant d’autoriser Firebase.");return@setOnCheckedChangeListener}
   prefs.edit().putBoolean("remote_157",checked).commit()
   report(if(checked)"Commandes Firebase salon autorisées pour cette paire seulement." else "Commandes Firebase salon désactivées.")
  }
  listOf("Lecture","Pause","+","-").forEach{op->button(if(op.length==1)"Volume $op" else op){control(op)}}
  button("Je confirme l’effet audio"){feedback(true)}
  button("Aucun effet entendu"){feedback(false)}
 }
 override fun onDestroy(){scope.cancel();super.onDestroy()}
}
