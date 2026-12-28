package fr.atelier.mobile
import android.content.Context
import com.google.home.*
import com.google.home.matter.standard.*
import com.google.home.google.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.json.*
/** Only the official Home API. Unsupported traits are not advertised or invoked. */
object DomotiqueHome {
 private var shared:HomeClient?=null
 @Synchronized fun client(context:Context):HomeClient{
  shared?.let{return it}
  val types=listOf(OnOffLightDevice,DimmableLightDevice,ExtendedColorLightDevice,ColorTemperatureLightDevice,
    OnOffPluginUnitDevice,DimmablePlugInUnitDevice,ThermostatDevice,TemperatureSensorDevice,SpeakerDevice,GoogleSpeakerPairDevice,GoogleSpeakerGroupDevice,GoogleTVDevice)
  val registry=FactoryRegistry(traits=listOf(OnOff,LevelControl,Thermostat,TemperatureMeasurement,MediaPlayback),types=types,entityTypes=emptyList())
  val app=context.applicationContext
  val errors=CoroutineExceptionHandler { _,failure ->
   if(failure is Exception || failure is LinkageError)HomeTrace.set(app,"sdk",HomeTrace.error(failure))
   else throw failure
  }
  return Home.getClient(app,HomeConfig(coroutineContext=Dispatchers.IO+errors,factoryRegistry=registry)).also{shared=it}
 }
 suspend fun permission(client:HomeClient)=client.hasPermissions().first{it!=PermissionsState.PERMISSIONS_STATE_UNINITIALIZED}
 private suspend fun allowed(client:HomeClient)=permission(client)==PermissionsState.GRANTED
 private fun safeLight(d:HomeDevice)=d.has(OnOffLightDevice)||d.has(DimmableLightDevice)||d.has(ExtendedColorLightDevice)||d.has(ColorTemperatureLightDevice)
 private fun safePlug(d:HomeDevice)=d.has(OnOffPluginUnitDevice)||d.has(DimmablePlugInUnitDevice)
 @JvmStatic fun inventory(context:Context):JSONArray=runBlocking(Dispatchers.IO){
  fun step(code:String)=HomeTrace.set(context,"scan",code)
  step("client_pending")
  val client=client(context)
  step("permissions_pending")
  val access=withTimeout(10000){permission(client)}
  if(access==PermissionsState.PERMISSIONS_STATE_UNAVAILABLE){step("unavailable_pending");throw IllegalStateException()}
  if(access!=PermissionsState.GRANTED){HomeTrace.set(context,"consent","not_granted");throw SecurityException()}
  HomeTrace.set(context,"consent","granted")
  step("devices_pending")
  val rows=withTimeout(15000){client.devices().first()}
  check(rows.size<=1000)
  step("traits_pending")
  val arr=JSONArray()
  val deadline=System.nanoTime()+4000000000L
  for(d in rows){
    ensureActive()
    val light=safeLight(d)
    val plug=safePlug(d)
    val tv=d.has(GoogleTVDevice)
    val speaker=d.has(SpeakerDevice)||d.has(GoogleSpeakerPairDevice)||d.has(GoogleSpeakerGroupDevice)
    val ordinary=light||plug||d.has(ThermostatDevice)||d.has(TemperatureSensorDevice)
    val caps=JSONArray()
    if(tv||speaker){
     // A device-level has(trait) can disagree with the actual type trait.
     // Use the same unique accessible trait as execute(), and fail closed on ambiguity or timeout.
     caps.put("state")
     val kinds=try{withTimeoutOrNull(1800){d.types().first()}}catch(e:CancellationException){throw e}catch(e:Exception){null}
     if(kinds?.mapNotNull{it.trait(MediaPlayback)}?.singleOrNull()!=null)caps.put("media-play").put("media-pause").put("media-stop")
     if(kinds?.mapNotNull{it.trait(LevelControl)}?.singleOrNull()!=null)caps.put("volume-up").put("volume-down")
     if(tv&&kinds?.filterIsInstance<GoogleTVDevice>()?.mapNotNull{it.trait(OnOff)}?.singleOrNull()!=null)caps.put("on").put("off")
    }else{
     if(ordinary){
     caps.put("state")
     if((light||plug)&&d.has(OnOff))caps.put("on").put("off")
     if(light&&d.has(LevelControl))caps.put("brightness")
     if(d.has(ThermostatDevice)&&d.has(Thermostat))caps.put("temperature").put("temperature-set")
     if(d.has(TemperatureSensorDevice)&&d.has(TemperatureMeasurement)&&!caps.toString().contains("temperature"))caps.put("temperature")
     }
    }
    val room=if(System.nanoTime()>=deadline)"" else try{withTimeoutOrNull(400){d.room()?.name}?:""}
     catch(e:CancellationException){throw e}catch(e:Exception){""}
    arr.put(JSONObject().put("provider","google").put("id",d.id.toString()).put("name",d.name).put("room",room).put("caps",caps).put("tv",tv))
  }
  step(if(arr.length()==0)"empty" else "connected")
  arr
 }
 @JvmStatic fun execute(context:Context,id:String,op:String,value:Int,expires:Long):JSONObject=runBlocking(Dispatchers.IO){
  val result=JSONObject().put("provider","google").put("operation",op)
  try{withTimeout(12000){
   val client=client(context)
   if(!allowed(client))return@withTimeout result.put("state","permission_required")
   val d=client.devices().first().singleOrNull{it.id.toString()==id}?:return@withTimeout result.put("state","not_found")
   if(d.has(GoogleTVDevice)||d.has(SpeakerDevice)||d.has(GoogleSpeakerPairDevice)||d.has(GoogleSpeakerGroupDevice)){
    val kinds=d.types().first()
    val media=kinds.mapNotNull{it.trait(MediaPlayback)}.singleOrNull()
    val level=kinds.mapNotNull{it.trait(LevelControl)}.singleOrNull()
    // Never route power to a speaker or another type within a multi-endpoint device.
    val power=kinds.filterIsInstance<GoogleTVDevice>().mapNotNull{it.trait(OnOff)}.singleOrNull()
    result.put("media_control_available",media!=null).put("volume_control_available",level!=null).put("power_control_available",power!=null)
    power?.onOff?.let{result.put("on",it)}
    level?.currentLevel?.let{result.put("observed_level",it.toInt())}
    level?.minLevel?.let{result.put("observed_min_level",it.toInt())}
    level?.maxLevel?.let{result.put("observed_max_level",it.toInt())}
    if(op=="state")return@withTimeout result.put("state","observed")
    if(System.currentTimeMillis()/1000L>=expires||!allowed(client)||!DomotiqueGrant.allowed(context,"google",id,op))return@withTimeout result.put("state","refused")
    when(op){
     "on","off"->{
      if(power==null)return@withTimeout result.put("state","unsupported")
      if(op=="on")power.on() else power.off()
      // The SDK accepting a power request does not prove that the display switched.
      return@withTimeout result.put("state","home_accepted").put("requested_power",op=="on").put("observed_effect",false)
     }
     "media-play","media-pause","media-stop"->{
      if(media==null)return@withTimeout result.put("state","unsupported")
      val response=when(op){"media-play"->media.play().status;"media-pause"->media.pause().status;else->media.stop().status}
      return@withTimeout result.put("state",if(response==MediaPlaybackTrait.StatusEnum.Success)"home_accepted" else "refused").put("observed_effect",false)
     }
     "volume-up","volume-down"->{
      val cur=level?.currentLevel?.toInt()
      if(level==null||cur==null)return@withTimeout result.put("state","unsupported")
      val next=SalonControlPolicy.next(cur,level.minLevel?.toInt()?:0,level.maxLevel?.toInt()?:254,op=="volume-up")
      if(next<0)return@withTimeout result.put("state","volume_range_invalid")
      if(next==cur)return@withTimeout result.put("state","volume_limit_reached")
      val flags=LevelControlTrait.OptionsBitmap(false,false);level.moveToLevel(next.toUByte(),null,flags,flags)
      return@withTimeout result.put("state","home_accepted").put("previous_level",cur).put("requested_level",next).put("observed_effect",false)
     }
     else->return@withTimeout result.put("state","unsupported")
    }
   }
   val kind=d.types().first()
   val onOff=kind.mapNotNull{it.trait(OnOff)}.singleOrNull()
   val level=kind.mapNotNull{it.trait(LevelControl)}.singleOrNull()
   val thermostat=kind.mapNotNull{it.trait(Thermostat)}.singleOrNull()
   if(op=="state"){
    if(safeLight(d)||safePlug(d))onOff?.onOff?.let{result.put("on",it)}
    if(safeLight(d))level?.currentLevel?.let{result.put("level",it.toInt())}
    thermostat?.localTemperature?.let{result.put("temperature_c",it.toDouble()/100)}
    thermostat?.occupiedHeatingSetpoint?.let{result.put("heat_setpoint_c",it.toDouble()/100)}
    thermostat?.occupiedCoolingSetpoint?.let{result.put("cool_setpoint_c",it.toDouble()/100)}
    return@withTimeout result.put("state","observed")
   }
   if(System.currentTimeMillis()/1000L>=expires||!allowed(client)||!DomotiqueGrant.allowed(context,"google",id,op))return@withTimeout result.put("state","refused")
   when(op){
    "on","off"->{if((!safeLight(d)&&!safePlug(d))||onOff==null)return@withTimeout result.put("state","unsupported");if(op=="on")onOff.on() else onOff.off()}
    "brightness"->{if(!safeLight(d)||level==null||value !in 0..100)return@withTimeout result.put("state","unsupported");val min=level.minLevel?.toInt()?:1;val max=level.maxLevel?.toInt()?:254;if(min !in 1..254||max !in min..254)return@withTimeout result.put("state","unknown_range");val next=min+(max-min)*value/100;val flags=LevelControlTrait.OptionsBitmap(false,false);level.moveToLevel(next.toUByte(),null,flags,flags)}
    "temperature-set"->{
      if(!d.has(ThermostatDevice)||thermostat==null||value !in 10..28)return@withTimeout result.put("state","unsupported")
      val requested=(value*100).toShort()
      when(thermostat.systemMode){
       ThermostatTrait.SystemModeEnum.Heat->{val lo=thermostat.minHeatSetpointLimit?:thermostat.absMinHeatSetpointLimit;val hi=thermostat.maxHeatSetpointLimit?:thermostat.absMaxHeatSetpointLimit;if(lo==null||hi==null||requested !in lo..hi)return@withTimeout result.put("state","unknown_range");thermostat.update{setOccupiedHeatingSetpoint(requested)}}
       ThermostatTrait.SystemModeEnum.Cool->{val lo=thermostat.minCoolSetpointLimit?:thermostat.absMinCoolSetpointLimit;val hi=thermostat.maxCoolSetpointLimit?:thermostat.absMaxCoolSetpointLimit;if(lo==null||hi==null||requested !in lo..hi)return@withTimeout result.put("state","unknown_range");thermostat.update{setOccupiedCoolingSetpoint(requested)}}
       else->return@withTimeout result.put("state","mode_unsupported")
      }
    }
    else->return@withTimeout result.put("state","unsupported")
   }
   result.put("state","home_accepted").put("observed_effect",false)
  }}catch(e:LinkageError){result.put("state","not_confirmed").put("reason","sdk_linkage")}catch(e:Exception){result.put("state","not_confirmed")}
 }
}
