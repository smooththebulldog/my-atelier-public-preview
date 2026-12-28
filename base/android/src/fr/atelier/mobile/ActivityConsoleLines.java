package fr.atelier.mobile;
import java.util.*;
/** Only fixed labels and bounded numeric counters can enter the activity console. */
final class ActivityConsoleLines {
 private static String action(String a){
  if(a==null)return null;
  switch(a){
   case "salon-play":return "Lecture salon";
   case "salon-pause":return "Pause salon";
   case "salon-level":return "Volume salon";
   case "console-open":return "Ouverture console";
   case "console-close":return "Fermeture console";
   case "ui-projects":return "Projets";
   case "ui-apk":return "APK et clés";
   case "ui-console":return "Console";
   case "ui-settings":return "Réglages";
   case "ui-selector":case "ui-selector-close":return "Sélecteur";
   case "phone-open-whatsapp":case "whatsapp-open":return "Ouverture WhatsApp";
   case "whatsapp-draft":return "Brouillon WhatsApp";
   case "phone-update-browser":return "Lien de mise à jour";
   case "phone-open-youtube-music":return "YouTube Music";
   case "phone-music-search":case "phone-music-background-search":case "phone-music-browser-search":return "Recherche musicale";
   case "phone-music-background":case "phone-music-browser-play":return "Lecture musicale";
   case "phone-music-browser-pause":return "Pause musicale";
   case "phone-cast-salon":return "Guide Cast";
   case "phone-open-waze":return "Waze";
   case "phone-waze-search":return "Recherche Waze";
   case "phone-route-sony":return "Sortie audio";
   case "phone-media-up":case "phone-media-down":return "Volume média";
   case "relay-status":return "Diagnostic";
   case "relay-update":case "update":return "Mise à jour";
   case "relay-build":return "Compilation";
   case "relay-stop":return "Arrêt compilation";
   case "source-transfer":return "Transfert sources";
   case "relay-catalogue":return "Catalogue";
   default:return null;
  }
 }
 static String command(String a,String state,String transport){
  String what=action(a);if(what==null||state==null)return null;
  String channel="fcm".equals(transport)?"Firebase":"drive".equals(transport)?"Drive":"drive_signed".equals(transport)?"Drive signé":"local".equals(transport)?"Local":null;
  if(channel==null)return null;
  String label;
  switch(state){
   case "home_accepted":label="INFO | Réponse favorable de Home · son non confirmé";break;
   case "home_unknown":label="ATTENTE | Résultat inconnu";break;
   case "home_heard":label="OK | Effet audio confirmé par utilisateur";break;
   case "home_not_heard":label="INFO | Aucun effet entendu par utilisateur";break;
   case "pending":label="INFO | Commande reçue";break;
   case "executing":label="EN COURS | Commande en traitement";break;
   case "applied":label=a.startsWith("phone-")?"ATTENTE | Action demandée, non confirmée":"OK | Action exécutée";break;
   case "requested":case "search_requested_unconfirmed":case "play_requested_unconfirmed":case "launch_requested_unconfirmed":case "browser_requested_unconfirmed":case "link_verification_requested":case "metadata_check_requested":label="ATTENTE | Action demandée, non confirmée";break;
   case "music_browser_connecting":label="EN COURS | Connexion au lecteur";break;
   case "music_requested_unconfirmed":label="ATTENTE | Lecture demandée, non confirmée";break;
   case "waiting_foreground":case "notification_requested":label="ATTENTE | Retour dans My Atelier";break;
   case "music_browser_timeout":case "music_browser_unavailable":case "music_browser_disconnected":case "music_browser_context_lost":case "music_browser_ambiguous":case "music_browser_action_unsupported":case "music_browser_wrong_session":case "music_browser_permission_or_context_required":case "music_browser_refused":case "link_verification_refused":case "browser_refused":case "android_refused":case "display_unavailable":case "refused":case "link_context_lost":case "expired":case "launch_permission_required":case "permission_local_required":label="ERREUR | Action refusée ou interrompue";break;
   case "music_playing":case "music_paused":case "music_playing_confirmed":case "music_pause_confirmed":case "music_browser_playing":case "music_browser_paused":case "media_volume_adjusted":case "sony_selected":case "phone_speaker_selected":label="OK | État confirmé par le téléphone";break;
   default:return null;
  }
  return label+" · "+what+" · "+channel;
 }
 static String sdk(String state){
  if(state==null)return null;
  switch(state){
   case "telechargement":return "EN COURS | SDK Google Home · téléchargement Wi-Fi";
   case "verification":return "EN COURS | SDK Google Home · vérification des empreintes";
   case "verifie":return "OK | SDK Google Home 1.12.0 · cache vérifié";
   case "wifi_requis":return "ATTENTE | SDK Google Home · Wi-Fi requis";
   case "stockage_insuffisant":return "ATTENTE | SDK Google Home · espace insuffisant";
   case "connexion_requise":case "consentement_google":return "ATTENTE | SDK Google Home · connexion Drive nécessaire";
   case "connexion_temporaire":case "quota_temporaire":return "ATTENTION | SDK Google Home · transfert interrompu, reprise possible";
   case "import_interrompu":return "ATTENTION | SDK Google Home · import interrompu";
   case "empreinte_differente":return "ERREUR | SDK Google Home · empreinte incorrecte";
   default:return null;
  }
 }
 static String engine(String state){
  if(state==null)return null;
  switch(state){
   case "telechargement":return "EN COURS | Nouveaux moteurs · téléchargement Wi-Fi";
   case "verification":return "EN COURS | Nouveaux moteurs · vérification des empreintes";
   case "cache_verifie":return "OK | Archives moteurs vérifiées · activation non validée";
   case "pause_demandee":return "INFO | Pause import moteurs demandée";
   case "renouvellement_drive":return "EN COURS | Renouvellement accès Drive · reprise au dernier octet";
   case "pause":return "ATTENTE | Import moteurs en pause · reprise exacte possible";
   case "wifi_requis":return "ATTENTE | Nouveaux moteurs · Wi-Fi requis";
   case "stockage_insuffisant":return "ATTENTE | Nouveaux moteurs · espace insuffisant";
   case "compilation_en_cours":return "ATTENTE | Nouveaux moteurs · compilation prioritaire";
   case "connexion_requise":return "ATTENTE | Nouveaux moteurs · connexion Drive nécessaire";
   case "connexion_temporaire":case "quota_temporaire":case "import_interrompu":return "ATTENTION | Nouveaux moteurs · transfert interrompu, reprise possible";
   case "empreinte_differente":return "ERREUR | Nouveaux moteurs · empreinte incorrecte";
   default:return null;
  }
 }
 static String update(String state){
  if(state==null)return null;
  switch(state){
   case "direct_received":case "accepted":return "INFO | Mise à jour · demande reçue";
   case "preparing":return "EN COURS | Mise à jour · préparation";
   case "ready_to_install":return "OK | APK vérifié · prêt pour confirmation Android";
   case "refused":case "failed":return "ERREUR | Mise à jour · opération refusée";
   default:return null;
  }
 }
 static String progress(String kind,long received,long total,long bps,long elapsed){
  String name="sdk".equals(kind)?"SDK Home":"update".equals(kind)?"Mise à jour":"engine".equals(kind)?"Nouveaux moteurs":null;
  if(name==null||total<=0||total>1073741824L||received<0||received>total||bps<0||bps>1073741824L||elapsed<0||elapsed>86400)return null;
  return String.format(Locale.FRANCE,"EN COURS | %s · %d %% · %.1f/%.1f Mio · %.1f Mio/s · %d s",name,received*100/total,received/1048576d,total/1048576d,bps/1048576d,elapsed);
 }
 private ActivityConsoleLines(){}
}
