package fr.atelier.mobile;
/** Never claims a device is selected or changes the system communication route. */
final class MusicRoutePolicy {
 static String plan(boolean protectCall,boolean castGuideAvailable,boolean bluetoothOutputAvailable){
  if(!protectCall)return "play_request";
  if(castGuideAvailable)return "cast_guide";
  return bluetoothOutputAvailable?"bluetooth_guide":"phone_guide";
 }
 private MusicRoutePolicy(){}
}
