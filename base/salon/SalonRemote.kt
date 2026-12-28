package fr.atelier.mobile

import android.content.Context
import com.google.home.*
import com.google.home.matter.standard.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.json.JSONObject

/** Signed, opt-in commands for the already locally confirmed Google Home speaker pair. */
object SalonRemote {
 @JvmStatic fun execute(context: Context, op: String): JSONObject = runBlocking(Dispatchers.IO) {
  val app=context.applicationContext
  val prefs=app.getSharedPreferences("salon_139",Context.MODE_PRIVATE)
  val result=JSONObject().put("target","Enceintes salon").put("operation",op)
  if(!SalonControlPolicy.allowed(op))return@runBlocking result.put("state","refused")
  val bound=prefs.getString("id",null)
  val enabled=prefs.getBoolean("remote_157",false)
  result.put("bound",!bound.isNullOrEmpty()).put("remote_enabled",enabled)
  if(bound.isNullOrEmpty()||!enabled)return@runBlocking result.put("state","requires_local_salon_grant")
  try {
   withTimeout(7500L) {
    val client=DomotiqueHome.client(app)
    val permission=client.hasPermissions().first {it!=PermissionsState.PERMISSIONS_STATE_UNINITIALIZED}
    val granted=permission==PermissionsState.GRANTED
    if(!granted)return@withTimeout result.put("state","google_home_permission_required")
    val matches=client.devices().first().filter {it.name.trim().equals("Enceintes salon",true)}
    val device=matches.singleOrNull()?:return@withTimeout result.put("state","speaker_absent_or_ambiguous")
    if(!SalonControlPolicy.target(device.name,device.id.toString(),bound,prefs.getBoolean("remote_157",false),granted)||prefs.getString("id",null)!=bound)
      return@withTimeout result.put("state","speaker_not_bound")
    if(!device.has(SpeakerDevice)&&!device.has(com.google.home.google.GoogleSpeakerPairDevice)&&!device.has(com.google.home.google.GoogleSpeakerGroupDevice))return@withTimeout result.put("state","speaker_type_unavailable")
    val kinds=device.types().first()
    val media=kinds.mapNotNull{it.trait(MediaPlayback)}.singleOrNull()
    val level=kinds.mapNotNull{it.trait(LevelControl)}.singleOrNull()
    result.put("media_control_available",media!=null).put("volume_control_available",level!=null)
    level?.currentLevel?.let{result.put("observed_level",it.toInt())}
    level?.minLevel?.let{result.put("observed_min_level",it.toInt())}
    level?.maxLevel?.let{result.put("observed_max_level",it.toInt())}
    if(op=="salon-status")return@withTimeout result.put("state","observed")
    // Recheck local grant immediately before every command. This never changes Android audio routing.
    currentCoroutineContext().ensureActive()
    if(!prefs.getBoolean("remote_157",false)||prefs.getString("id",null)!=bound)return@withTimeout result.put("state","local_grant_revoked")
    when(op){
     "salon-play","salon-pause","salon-stop"->{
      if(media==null)return@withTimeout result.put("state","media_control_unavailable")
      val response=when(op){
       "salon-play"->media.play().status
       "salon-pause"->media.pause().status
       else->media.stop().status
      }
      result.put("google_home_response",response.toString()).put("state",if(response==MediaPlaybackTrait.StatusEnum.Success)"home_accepted" else "refused")
      // Play resumes the current media; it cannot guarantee that a fresh music selection starts.
      if(op=="salon-play")result.put("new_music_selection_confirmed",false)
      result
     }
     "salon-volume-up","salon-volume-down"->{
      val cur=level?.currentLevel?.toInt()
      if(level==null||cur==null)return@withTimeout result.put("state","volume_unavailable")
      val next=SalonControlPolicy.next(cur,level.minLevel?.toInt()?:0,level.maxLevel?.toInt()?:254,op=="salon-volume-up")
      if(next<0)return@withTimeout result.put("state","volume_range_invalid")
      if(next==cur)return@withTimeout result.put("state","volume_limit_reached")
      val empty=LevelControlTrait.OptionsBitmap(false,false)
      level.moveToLevel(next.toUByte(),null,empty,empty)
      result.put("previous_level",cur).put("requested_level",next).put("state","home_accepted").put("audible_effect_confirmed",false)
      result
     }
     else->result.put("state","refused")
    }
   }
  } catch(e:TimeoutCancellationException){result.put("state","not_confirmed").put("reason","google_home_timeout")}
    catch(e:LinkageError){result.put("state","not_confirmed").put("reason","sdk_linkage")}
    catch(e:Exception){result.put("state","not_confirmed").put("reason","google_home_unavailable")}
 }
}
