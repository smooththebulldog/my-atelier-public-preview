package fr.atelier.mobile;
import java.util.Map;import com.google.firebase.messaging.FirebaseMessagingService;import com.google.firebase.messaging.RemoteMessage;
/** Accept only short-lived, signed, device-bound console commands. Never launches UI directly. */
public final class AtelierFirebaseService extends FirebaseMessagingService {
 @Override public void onNewToken(String token){PushRelay.recordToken(this,token);}
 @Override public void onMessageReceived(RemoteMessage message){if(message==null||!PushRelay.receiving(this))return;try{
  Map<String,String> p=message.getData();if(!p.keySet().equals(java.util.Set.of("device","id","payload","sig"))&&!p.keySet().equals(java.util.Set.of("device","id","payload","sig","reply_token","reply_sig")))return;
  String device=PushRelay.device(this);if(!device.equals(p.get("device")))return;long received=System.currentTimeMillis();byte[] raw=SignedPush.verifyRaw(PushRelay.commandKey(this),device,p.get("payload"),p.get("sig"));
  if(p.size()==6)FirebaseReceipt.register(this,device,p.get("id"),raw,p.get("reply_token"),p.get("reply_sig"));
  if(new String(raw,java.nio.charset.StandardCharsets.US_ASCII).contains("\"action\":\"whatsapp-open\"")||new String(raw,java.nio.charset.StandardCharsets.US_ASCII).contains("\"action\":\"whatsapp-draft\"")){WhatsAppCommands.receive(this,raw,p.get("id"));return;}
  if(new String(raw,java.nio.charset.StandardCharsets.US_ASCII).contains("\"action\":\"sign-request\"")){VoiceSign.accept(this,raw,p.get("id"));return;}
  if(new String(raw,java.nio.charset.StandardCharsets.US_ASCII).contains("\"action\":\"drive-delivery\"")){DriveDelivery.accept(this,raw,p.get("id"));return;}
  if(new String(raw,java.nio.charset.StandardCharsets.US_ASCII).contains("\"action\":\"handoff\"")){Handoff.accept(this,raw,p.get("id"));return;}
  try{PushWakeTicket local=PushWakeTicket.parse(raw,p.get("id"),received/1000);if("diagnostic-local".equals(local.action)){OfflineDiagnostic.capture(this,local);return;}}catch(IllegalArgumentException other){}
  if(!PushRelay.allowed(this))return;
  try{AtelierControlTicket control=AtelierControlTicket.parse(raw,p.get("id"),received/1000);AtelierControl.receive(this,control);return;}catch(IllegalArgumentException notAtelier){}
  try{RemoteUpdateTicket offer=RemoteUpdateTicket.parseSource(raw,p.get("id"),received/1000,true);DirectSource.accept(this,offer,raw);return;}catch(IllegalArgumentException notSource){}
  RemoteUpdateTicket update=null;try{update=RemoteUpdateTicket.parsePush(raw,p.get("id"),received/1000,RemoteUpdate.current(this));}catch(IllegalArgumentException notUpdate){}
  if(update!=null){RemoteUpdate.acceptPush(this,update,raw);return;}
  RemoteConsoleTicket ticket;try{ticket=RemoteConsoleTicket.parse(raw,p.get("id"),received/1000);}catch(IllegalArgumentException notConsole){PushWake.accept(this,PushWakeTicket.parse(raw,p.get("id"),received/1000),received);return;}
  if(ticket.expires-ticket.issued>120)return;if(PhonePolicy.background(ticket.action)){PhoneCommands.receive(this,ticket);return;}RemoteConsole.acceptPush(this,ticket,DriveMailbox.sha256(raw),received);
 }catch(Exception ignored){/* no payloads, tokens or secrets in logs; invalid message is ignored */}}
}
