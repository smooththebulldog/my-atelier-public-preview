package fr.atelier.mobile;
import android.content.Context;
import android.media.AudioRecord;
import android.media.AudioFormat;
import android.media.MediaRecorder;
import android.os.Build;
import org.json.*;
import org.vosk.*;
import java.io.*;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.zip.*;

/** User-started foreground capture. No audio persistence, network, or Android dictation while waiting. */
final class SilentWakeDetector implements Runnable {
 interface Listener { void ended(SilentWakeDetector source, boolean detected, boolean cancelled, boolean failed); }
 private static final String NAME="vosk-model-small-fr-0.22";
 private static final String DIGEST="cabf6180e177eb9b3a9a9d43a437bd5e549f3a7d09525e5d69a3fed787be12ad";
 private static final Object INSTALL_LOCK=new Object();
 private final Context context;private final Listener listener;private final int sensitivity;private final VoiceWakeMetrics metrics;
 private volatile boolean cancelled;private volatile AudioRecord recorder;
 SilentWakeDetector(Context context,int sensitivity,VoiceWakeMetrics metrics,Listener listener){this.context=context.getApplicationContext();this.listener=listener;this.sensitivity=sensitivity;this.metrics=metrics;}
 void start(){new Thread(this,"dot-local-wake").start();}
 void cancel(){cancelled=true;AudioRecord r=recorder;if(r!=null)try{r.stop();}catch(RuntimeException ignored){}}
 @Override public void run(){
  boolean detected=false,failed=false;
  try{
   File dir=prepareModel();if(cancelled)return;
   LibVosk.setLogLevel(LogLevel.WARNINGS);
   try(Model model=new Model(dir.getAbsolutePath());Recognizer recognizer=new Recognizer(model,16000f,SilentWakePolicy.GRAMMAR)){
    recognizer.setWords(true);
    if(cancelled)return;
    int size=AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
    if(size<=0)throw new IOException("audio buffer");
    AudioRecord audio=new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,Math.max(6400,size));
    recorder=audio;
    try{
     if(cancelled)return;
     if(audio.getState()!=AudioRecord.STATE_INITIALIZED)throw new IOException("microphone unavailable");
     audio.startRecording();
     if(audio.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IOException("microphone not recording");
     short[] pcm=new short[1600];
     SilentWakeGate gate=new SilentWakeGate(sensitivity);
     SilentWakeGate.Sink sink=new SilentWakeGate.Sink(){
      public void begin(){recognizer.reset();}
      public boolean feed(short[] samples,int n){return !cancelled&&recognizer.acceptWaveForm(samples,n)&&isWake(recognizer.getResult(),sensitivity);}
     };
     try{
      while(!cancelled&&!DotVoicePilotService.callMode(context)){
       int n=audio.read(pcm,0,pcm.length);
       if(cancelled)break;
       if(n<0)throw new IOException("audio read");
       if(Build.VERSION.SDK_INT>=29){android.media.AudioRecordingConfiguration cfg=audio.getActiveRecordingConfiguration();if(cfg!=null&&cfg.isClientSilenced())throw new IOException("microphone reserved");}
       if(n>0){
        long before=android.os.Debug.threadCpuTimeNanos(),oldFed=gate.fedSamples();
        boolean heard=sensitivity<0?sink.feed(pcm,n):gate.process(pcm,n,sink);
        metrics.frame(n,sensitivity<0?n:gate.fedSamples()-oldFed,android.os.Debug.threadCpuTimeNanos()-before);
        if(heard){detected=true;break;}
       }
      }
     }finally{gate.clear();Arrays.fill(pcm,(short)0);}
    }finally{recorder=null;try{audio.stop();}catch(RuntimeException ignored){}audio.release();}
   }
  }catch(Exception|LinkageError refused){failed=!cancelled;}
  finally{listener.ended(this,detected&&!cancelled,cancelled,failed);}
 }
 private static boolean isWake(String result,int sensitivity){
  try{JSONObject json=new JSONObject(result);JSONArray words=json.optJSONArray("result");if(words==null||words.length()!=2)return false;
   JSONObject a=words.getJSONObject(0),b=words.getJSONObject(1);return SilentWakePolicy.matches(json.optString("text"),a.optDouble("conf",0),b.optDouble("conf",0),sensitivity);
  }catch(JSONException invalid){return false;}
 }
 private File prepareModel()throws Exception{
  synchronized(INSTALL_LOCK){
   File dir=new File(context.getNoBackupFilesDir(),NAME);File marker=new File(dir,".verified-173");
   if(marker.isFile()&&DIGEST.equals(new String(Files.readAllBytes(marker.toPath()),java.nio.charset.StandardCharsets.UTF_8)))return dir;
   if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("model directory");
   java.security.MessageDigest hash=java.security.MessageDigest.getInstance("SHA-256");
   Set<String> expected=new HashSet<>(Arrays.asList("conf/model.conf","conf/mfcc.conf","am/final.mdl","graph/HCLr.fst","graph/Gr.fst","graph/disambig_tid.int","graph/phones/word_boundary.int","ivector/splice.conf","ivector/final.dubm","ivector/global_cmvn.stats","ivector/final.mat","ivector/online_cmvn.conf","ivector/final.ie","README"));
   // Hash the packaged archive before extracting; never accept arbitrary files or paths.
   try(InputStream in=context.getAssets().open("voice/"+NAME+".zip")){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1){if(cancelled)throw new IOException("cancelled");hash.update(b,0,n);}}
   StringBuilder hex=new StringBuilder();for(byte b:hash.digest())hex.append(String.format(java.util.Locale.ROOT,"%02x",b&255));if(!DIGEST.equals(hex.toString()))throw new IOException("model hash");
   try(ZipInputStream zip=new ZipInputStream(context.getAssets().open("voice/"+NAME+".zip"))){ZipEntry entry;byte[] b=new byte[65536];long total=0;
    while((entry=zip.getNextEntry())!=null){if(cancelled)throw new IOException("cancelled");if(entry.isDirectory())continue;String name=entry.getName();if(!name.startsWith(NAME+"/"))throw new IOException("model entry");String rel=name.substring(NAME.length()+1);if(!expected.remove(rel))throw new IOException("unknown model entry");File out=new File(dir,rel);File parent=out.getParentFile();if(!parent.isDirectory()&&!parent.mkdirs())throw new IOException("model path");try(FileOutputStream file=new FileOutputStream(out)){int n;while((n=zip.read(b))!=-1){if(cancelled||(total+=n)>100_000_000L)throw new IOException("model limit");file.write(b,0,n);}}}
   }
   if(!expected.isEmpty())throw new IOException("incomplete model");try(FileOutputStream f=new FileOutputStream(marker)){f.write(DIGEST.getBytes(java.nio.charset.StandardCharsets.UTF_8));}return dir;
  }
 }
}
