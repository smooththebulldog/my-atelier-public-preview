package fr.atelier.mobile;
import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.*;
import java.io.*;

public class LegacyActivity extends Activity {
    private static final String PERMISSION="com.termux.permission.RUN_COMMAND";
    private static final int EXPORT=41, GRANT=42;
    private static final String FILE="Android-Atelier-Mobile-moteur.zip";
    private static final String COMMAND="termux-setup-storage\n\npkg install unzip\n\nunzip -o ~/storage/downloads/"+FILE+" -d ~/atelier-install\n\nbash ~/atelier-install/install.sh\n\natelier-sdk\n\natelier-mobile";
    private LinearLayout root;
    private TextView status;
    private int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
    private GradientDrawable bg(int color,int radius){GradientDrawable b=new GradientDrawable();b.setColor(color);b.setCornerRadius(dp(radius));return b;}
    private TextView text(String value,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(null,Typeface.BOLD);return t;}
    private void add(View v,int top){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(top);root.addView(v,lp);}
    private Button btn(String label, boolean primary, Runnable fn){Button b=new Button(this);b.setAllCaps(false);b.setText(label);b.setTextColor(primary?Color.rgb(16,31,53):Color.rgb(213,229,255));b.setTextSize(15);b.setBackground(bg(primary?Color.rgb(142,186,255):Color.rgb(42,57,79),12));b.setMinHeight(dp(50));b.setPadding(dp(12),dp(10),dp(12),dp(10));b.setOnClickListener(v->fn.run());return b;}
    private void status(String msg){status.setText(msg);Toast.makeText(this,msg,Toast.LENGTH_LONG).show();}
    @Override public void onCreate(Bundle b){super.onCreate(b);
        getWindow().setStatusBarColor(Color.rgb(16,20,28));getWindow().setNavigationBarColor(Color.rgb(16,20,28));
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(Color.rgb(16,20,28));
        root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(20),dp(20),dp(20),dp(24));scroll.addView(root);
        scroll.setOnApplyWindowInsetsListener((v,insets)->{root.setPadding(dp(20)+insets.getSystemWindowInsetLeft(),dp(20)+insets.getSystemWindowInsetTop(),dp(20)+insets.getSystemWindowInsetRight(),dp(24)+insets.getSystemWindowInsetBottom());return insets.consumeSystemWindowInsets();});
        setContentView(scroll);
        TextView logo=text("A",30,Color.rgb(16,31,53),true);logo.setGravity(Gravity.CENTER);logo.setBackground(bg(Color.rgb(142,186,255),16));LinearLayout.LayoutParams logoParams=new LinearLayout.LayoutParams(dp(60),dp(60));root.addView(logo,logoParams);
        add(text("Android Atelier Mobile",27,Color.WHITE,true),14);
        add(text("Mode autonome · moteur Termux 0.3.7",14,Color.rgb(167,186,211),false),4);
        status=text("Installe le moteur dans Termux et autorise une fois un dossier Drive privé.",15,Color.rgb(166,217,193),false);status.setPadding(dp(13),dp(12),dp(13),dp(12));status.setBackground(bg(Color.rgb(28,44,45),12));add(status,18);
        add(btn("Ouvrir Android Atelier",true,this::startEngine),16);
        add(text("Première installation",19,Color.WHITE,true),25);
        add(btn("1 · Télécharger Termux officiel",false,()->open("https://f-droid.org/packages/com.termux/")),10);
        add(btn("2 · Enregistrer le moteur ZIP",false,this::exportEngine),9);
        add(text("Enregistre le ZIP dans Téléchargements sous le nom proposé.",13,Color.rgb(172,185,203),false),7);
        add(btn("3 · Copier les commandes Termux",false,this::copyCommands),9);
        add(btn("4 · Ouvrir Termux",false,this::openTermux),9);
        add(text("Exécute les commandes une par une ; confirme les demandes de stockage et de licence. Le moteur s’ouvrira dans le navigateur local.",14,Color.rgb(190,205,225),false),14);
        add(text("Lancement en un clic (facultatif)",18,Color.WHITE,true),24);
        add(text("Pour utiliser le bouton « Ouvrir Android Atelier », active allow-external-apps dans les propriétés Termux et autorise uniquement ce lanceur à exécuter son moteur fixe. Tu peux conserver le mode manuel sans cette autorisation.",14,Color.rgb(190,205,225),false),8);
        add(btn("Copier la commande d'autorisation",false,this::copyPermissionCommand),10);
        add(text("Ne copie jamais de mot de passe ou de clé dans les commandes. Tu importeras tes clés de signature originales dans l’interface locale.",13,Color.rgb(167,186,211),false),18);
    }
    private void open(String url){try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}catch(Exception e){status("Aucun navigateur disponible.");}}
    private void copy(String value){android.content.ClipboardManager c=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);c.setPrimaryClip(android.content.ClipData.newPlainText("Commandes Android Atelier",value));status("Commandes copiées.");}
    private void copyCommands(){copy(COMMAND);}
    private void copyPermissionCommand(){copy("mkdir -p ~/.termux; touch ~/.termux/termux.properties; sed -i '/^[[:space:]]*allow-external-apps[[:space:]]*=/d' ~/.termux/termux.properties; printf '\\nallow-external-apps = true\\n' >> ~/.termux/termux.properties; termux-reload-settings");}
    private void exportEngine(){Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.setType("application/zip");i.addCategory(Intent.CATEGORY_OPENABLE);i.putExtra(Intent.EXTRA_TITLE,FILE);startActivityForResult(i,EXPORT);}
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(request==EXPORT&&result==RESULT_OK&&data!=null&&data.getData()!=null){try(InputStream in=ToolStore.open(this,ToolPacks.LEGACY);OutputStream out=getContentResolver().openOutputStream(data.getData())){if(out==null)throw new IOException();byte[] buffer=new byte[8192];int n;while((n=in.read(buffer))!=-1)out.write(buffer,0,n);status("Moteur ZIP enregistré.");}catch(IOException e){status("Impossible d’enregistrer le ZIP.");}}}
    private void openTermux(){Intent i=getPackageManager().getLaunchIntentForPackage("com.termux");if(i!=null)startActivity(i);else status("Installe Termux officiel d’abord.");}
    private void startEngine(){if(getPackageManager().getLaunchIntentForPackage("com.termux")==null){status("Termux non installé.");return;}if(checkSelfPermission(PERMISSION)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{PERMISSION},GRANT);return;}runEngine();}
    private void runEngine(){try{Intent i=new Intent("com.termux.RUN_COMMAND");i.setClassName("com.termux","com.termux.app.RunCommandService");i.putExtra("com.termux.RUN_COMMAND_PATH","/data/data/com.termux/files/usr/bin/atelier-mobile");i.putExtra("com.termux.RUN_COMMAND_WORKDIR","/data/data/com.termux/files/home");i.putExtra("com.termux.RUN_COMMAND_BACKGROUND",false);i.putExtra("com.termux.RUN_COMMAND_SESSION_ACTION","0");startService(i);status("Demande de lancement envoyée. Si rien ne s’ouvre, utilise atelier-mobile dans Termux.");}catch(Exception e){status("Autorise l’accès Termux, ou lance atelier-mobile manuellement.");}}
    @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);if(r==GRANT){if(g.length>0&&g[0]==PackageManager.PERMISSION_GRANTED)runEngine();else status("Mode manuel : ouvre Termux puis atelier-mobile.");}}
}
