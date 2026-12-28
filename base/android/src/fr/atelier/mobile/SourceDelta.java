package fr.atelier.mobile;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.json.*;
/** Optional private source cache. The request SHA remains the authority, never the map. */
final class SourceDelta {
    static final int MAP_MAX=128*1024,MAX_PARTS=1024,MAX=24*1024*1024;
    private static final String PROJECT="[a-z][a-z0-9-]{0,62}",SHA="[0-9a-f]{64}";
    private static final class Part {
        final int offset,length;final String sha;
        Part(int o,int n,String h){offset=o;length=n;sha=h;}
        String key(){return sha+":"+length;}
    }
    private static final class MapData{
        final String sha;final int size;final List<Part> parts;final byte[] raw;
        MapData(String h,int n,List<Part> p,byte[] b){sha=h;size=n;parts=p;raw=b;}
    }
    private static MapData parse(byte[] raw){
        if(raw==null||raw.length<1||raw.length>MAP_MAX)return null;
        try{
            JSONObject o=new JSONObject(new String(raw,java.nio.charset.StandardCharsets.UTF_8));
            String h=o.getString("sha256");int n=o.getInt("size");
            JSONArray list=o.getJSONArray("parts");
            if(o.getInt("schema")!=1||!h.matches(SHA)||n<1||n>MAX||list.length()<1||list.length()>MAX_PARTS)return null;
            int pos=0;List<Part> parts=new ArrayList<>();
            for(int i=0;i<list.length();i++){
                JSONObject p=list.getJSONObject(i);int length=p.getInt("length");String sha=p.getString("sha256");
                if(length<1||length>DurableTransfer.CHUNK||length>n-pos||!sha.matches(SHA))return null;
                parts.add(new Part(pos,length,sha));pos+=length;
            }
            return pos==n?new MapData(h,n,parts,raw):null;
        }catch(JSONException bad){return null;}
    }
    private static boolean verified(Path file,int size,String sha)throws IOException{
        return Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)&&Files.size(file)==size&&sha.equals(ModuleCache.hash(file));
    }
    private static MapData oldMap(Path p){
        try{return Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)&&Files.size(p)<=MAP_MAX?parse(Files.readAllBytes(p)):null;}
        catch(IOException e){return null;}
    }
    private static void move(Path temp,Path out)throws IOException{
        Files.move(temp,out,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
    }
    private static void save(Path cache,String project,Path file,MapData map){
        try{
            if(cache.toFile().getUsableSpace()<512L*1024*1024)return;
            Path zip=cache.resolve(project+".zip"),idx=cache.resolve(project+".json"),tmp=cache.resolve(project+".tmp"),mt=cache.resolve(project+".maptmp");
            if(Files.isSymbolicLink(zip)||Files.isSymbolicLink(idx)||Files.isSymbolicLink(tmp)||Files.isSymbolicLink(mt))return;
            Files.deleteIfExists(tmp);Files.copy(file,tmp);move(tmp,zip);
            Files.deleteIfExists(mt);
            if(map!=null){Files.write(mt,map.raw,StandardOpenOption.CREATE_NEW);move(mt,idx);}
            else Files.deleteIfExists(idx);
            List<Path> others=new ArrayList<>();
            try(DirectoryStream<Path> entries=Files.newDirectoryStream(cache,"*.zip")){
                for(Path p:entries)if(!p.equals(zip)&&p.getFileName().toString().matches(PROJECT+"[.]zip")&&Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS))others.add(p);
            }
            others.sort(Comparator.comparingLong(p->p.toFile().lastModified()));
            for(int i=0;i<others.size()-3;i++){
                Path p=others.get(i);String n=p.getFileName().toString();
                Files.deleteIfExists(p);Path m=cache.resolve(n.substring(0,n.length()-4)+".json");
                if(!Files.isSymbolicLink(m))Files.deleteIfExists(m);
            }
        }catch(IOException ignored){/* optional, a ticket remains valid without a persistent cache */}
    }
    private static void reconstruct(Path old,MapData previous,MapData goal,Path temp,DurableTransfer.Part remote)throws Exception{
        Map<String,Part> index=new HashMap<>();for(Part p:previous.parts)index.put(p.key(),p);
        Files.deleteIfExists(temp);
        try(RandomAccessFile from=new RandomAccessFile(old.toFile(),"r");OutputStream to=Files.newOutputStream(temp,StandardOpenOption.CREATE_NEW)){
            for(int i=0;i<goal.parts.size();){
                if(Thread.currentThread().isInterrupted())throw new InterruptedException();
                Part p=goal.parts.get(i),hit=index.get(p.key());
                if(hit!=null){
                    byte[] data=new byte[p.length];from.seek(hit.offset);from.readFully(data);
                    if(!p.sha.equals(DriveMailbox.sha256(data)))throw new IOException("Cache source altéré");
                    to.write(data);i++;continue;
                }
                // Consecutive missing segments share one bounded Drive Range request.
                int n=p.length,j=i+1;
                while(j<goal.parts.size()&&!index.containsKey(goal.parts.get(j).key())&&goal.parts.get(j).length<=DurableTransfer.CHUNK-n)n+=goal.parts.get(j++).length;
                byte[] data=remote.read(p.offset,n);if(data.length!=n)throw new EOFException("Plage source incomplète");
                // Final archive SHA also covers all downloaded bytes and their exact ordering.
                to.write(data);i=j;
            }
        }
        if(!verified(temp,goal.size,goal.sha))throw new IOException("Empreinte différentielle différente");
    }
    static synchronized byte[] read(Path cache,String project,Path dest,int size,String sha,byte[] manifest,DurableTransfer.Part remote)throws Exception{
        if(!project.matches(PROJECT)||!sha.matches(SHA)||size<1||size>MAX)throw new IllegalArgumentException();
        if(Files.isSymbolicLink(dest))throw new IOException("Cache source non conforme");
        MapData goal=parse(manifest);if(goal!=null&&(goal.size!=size||!goal.sha.equals(sha)))goal=null;
        if(Files.isSymbolicLink(cache))return DurableTransfer.read(dest,size,sha,remote);
        try{Files.createDirectories(cache);}catch(IOException unavailable){return DurableTransfer.read(dest,size,sha,remote);}
        Path old=cache.resolve(project+".zip"),idx=cache.resolve(project+".json"),temp=dest.resolveSibling(dest.getFileName()+".delta");
        if(Files.isSymbolicLink(temp))throw new IOException("Cache source non conforme");
        MapData previous=oldMap(idx);
        if(verified(dest,size,sha)){
            save(cache,project,dest,goal);return Files.readAllBytes(dest);
        }
        try{
            if(verified(old,size,sha)){
                Files.deleteIfExists(temp);Files.copy(old,temp);move(temp,dest);
                if(goal!=null)save(cache,project,dest,goal);
                return Files.readAllBytes(dest);
            }
            if(goal!=null&&previous!=null&&verified(old,previous.size,previous.sha)){
                reconstruct(old,previous,goal,temp,remote);move(temp,dest);
                save(cache,project,dest,goal);return Files.readAllBytes(dest);
            }
        }catch(InterruptedException stopped){throw stopped;}
         catch(DriveMailbox.Blocked denied){throw denied;}
         catch(IOException corrupt){if(Thread.currentThread().isInterrupted())throw new InterruptedException();}
        finally{Files.deleteIfExists(temp);}
        byte[] all=DurableTransfer.read(dest,size,sha,remote);save(cache,project,dest,goal);return all;
    }
}
