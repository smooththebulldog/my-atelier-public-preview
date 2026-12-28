package fr.atelier.mobile;
/** Scoped playback policy: no generic media keys or cross-app session discovery. */
final class MusicBrowserPolicy {
 static final String PACKAGE="com.google.android.apps.youtube.music";
 static boolean command(String a){return "phone-music-browser-play".equals(a)||"phone-music-browser-pause".equals(a)||"phone-music-browser-search".equals(a);}
 static boolean target(String pkg,boolean exported,boolean permitted){return PACKAGE.equals(pkg)&&exported&&permitted;}
 static boolean action(String a,long flags){long bit="phone-music-browser-play".equals(a)?4:"phone-music-browser-pause".equals(a)?2:"phone-music-browser-search".equals(a)?2048:0;return bit!=0&&(flags&bit)!=0;}
 static boolean confirmed(String a,int state){return ("phone-music-browser-play".equals(a)&&state==3)||("phone-music-browser-pause".equals(a)&&(state==2||state==1));}
 private MusicBrowserPolicy(){}
}
