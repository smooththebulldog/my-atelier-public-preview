package fr.atelier.mobile;
import java.util.*;
/** No arbitrary commands, intents, Bluetooth addresses, root or Accessibility. */
final class PhonePolicy {
 private static final Set<String> ACTIONS=Set.of("phone-route-sony","phone-media-up","phone-media-down","phone-settings-bluetooth","phone-settings-internet","phone-settings-volume","phone-open-favorite","phone-open-selected","phone-open-youtube-music","phone-open-waze","phone-open-whatsapp","phone-update-browser","phone-cast-salon","phone-waze-search","phone-music-search","phone-music-background","phone-music-background-search");
 static boolean allowed(String a){return a!=null&&(ACTIONS.contains(a)||MusicBrowserPolicy.command(a));}
 static boolean background(String a){return MusicBrowserPolicy.command(a)||"phone-route-sony".equals(a)||"phone-media-up".equals(a)||"phone-media-down".equals(a);}
 static boolean sony(String name,int type){return name!=null&&(type==7||type==26)&&name.toUpperCase(Locale.ROOT).contains("WF-C510");}
 static int choose(String[] names,int[] types){if(names.length!=types.length)return -1;for(int i=0;i<types.length;i++)if(sony(names[i],types[i]))return i;for(int i=0;i<types.length;i++)if(types[i]==2)return i;return -1;}
 static String openPackage(String a){if(a==null)return "";switch(a){case "phone-open-youtube-music":case "phone-music-search":case "phone-music-background":case "phone-music-background-search":case "phone-cast-salon":return "com.google.android.apps.youtube.music";case "phone-open-waze":case "phone-waze-search":return "com.waze";case "phone-open-whatsapp":return "com.whatsapp";default:return "";}}
 static String grant(String a){if(a==null)return "";switch(a){case "phone-open-youtube-music":case "phone-music-search":case "phone-music-background":case "phone-music-background-search":return "launch_youtube_music";case "phone-open-waze":case "phone-waze-search":return "launch_waze";case "phone-open-whatsapp":return "launch_whatsapp";case "phone-cast-salon":return "cast_salon";default:return "";}}
 static boolean queryAction(String a){return "phone-music-browser-search".equals(a)||"phone-update-browser".equals(a)||"phone-waze-search".equals(a)||"phone-music-search".equals(a)||"phone-music-background-search".equals(a);}
 private PhonePolicy(){}
}
