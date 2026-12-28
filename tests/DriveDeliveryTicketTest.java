package fr.atelier.mobile;
import java.security.*;
import java.util.UUID;
import java.nio.charset.StandardCharsets;
final class DriveDeliveryTicketTest {
 static void require(boolean x){if(!x)throw new AssertionError();}
 static void reject(Runnable r){try{r.run();throw new AssertionError("accepted");}catch(IllegalArgumentException expected){}}
 public static void main(String[] args)throws Exception{
  KeyPairGenerator g=KeyPairGenerator.getInstance("EC");g.initialize(256);KeyPair a=g.generateKeyPair(),b=g.generateKeyPair();
  String id=UUID.randomUUID().toString(), peer=PairingPolicy.fingerprint(a.getPublic()), sha="a".repeat(64),file="ValidDrive_ID-123";
  long now=1700000000;
  String s=DriveDeliveryTicket.create(id,now,now+120,peer,file,1024,"Test fichier.pdf",sha,a.getPrivate());
  DriveDeliveryTicket t=DriveDeliveryTicket.parse(s.getBytes(StandardCharsets.US_ASCII),id,now,a.getPublic());
  require(t.size==1024&&t.name.equals("Test fichier.pdf")&&t.file.equals(file)&&t.hash.equals(sha));
  reject(()->DriveDeliveryTicket.parse(s.getBytes(StandardCharsets.US_ASCII),id,now,b.getPublic()));
  reject(()->DriveDeliveryTicket.parse(s.getBytes(StandardCharsets.US_ASCII),id,now+120,a.getPublic()));
  reject(()->DriveDeliveryTicket.parse(s.replace("1024","1025").getBytes(StandardCharsets.US_ASCII),id,now,a.getPublic()));
  reject(()->DriveDeliveryTicket.parse(s.replace(file,"https://drive.example").getBytes(StandardCharsets.US_ASCII),id,now,a.getPublic()));
  reject(()->DeliveryFilePolicy.safeName("../bad"));
  require(DriveDeliveryTicket.MAX==256L*1024*1024);
  require(t.expectedDriveName().equals("Livraison-"+id+".bin"));
  require(t.matchesMetadata("Livraison-"+id+".bin",1024,sha,DriveDeliveryTicket.FOLDER,false,false,"application/octet-stream"));
  require(!t.matchesMetadata("Livraison-"+id+".bin",1024,sha,DriveDeliveryTicket.FOLDER,true,false,"application/octet-stream"));
  require(!t.matchesMetadata("Livraison-"+id+".bin",1024,sha,"wrong",false,false,"application/octet-stream"));
  require(!t.matchesMetadata("Livraison-"+id+".bin",1024,"b".repeat(64),DriveDeliveryTicket.FOLDER,false,false,"application/octet-stream"));
  require(t.matchesMetadata("Livraison-"+id+".bin",1024,sha,DriveDeliveryTicket.FOLDER,false,false,"application/x-zip"));
  require(t.matchesMetadata("Livraison-"+id+".bin",1024,sha,DriveDeliveryTicket.FOLDER,false,false,"application/pdf"));
  require(t.matchesMetadata("Livraison-"+id+".bin",1024,sha,DriveDeliveryTicket.FOLDER,false,false,"text/plain"));
  require(!t.matchesMetadata("Livraison-"+id+".bin",1024,sha,DriveDeliveryTicket.FOLDER,false,false,"application/vnd.google-apps.shortcut"));
  require(!t.matchesMetadata("Livraison-"+id+".bin",1024,sha,DriveDeliveryTicket.FOLDER,false,false,"application/vnd.google-apps.document"));
  System.out.println("Drive delivery signed ticket and private metadata: 17 checks passed");
 }
}
