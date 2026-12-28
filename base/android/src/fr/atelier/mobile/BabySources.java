package fr.atelier.mobile;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import java.security.*;
import java.nio.charset.StandardCharsets;

final class BabySources {
    static String hash(InputStream input)throws Exception {
        MessageDigest md=MessageDigest.getInstance("SHA-256");
        byte[] buf=new byte[32768];
        for(int n;(n=input.read(buf))!=-1;)md.update(buf,0,n);
        return String.format(Locale.ROOT,"%064x",new java.math.BigInteger(1,md.digest()));
    }
    static String validate(byte[] bytes,InputStream list)throws Exception {
        Map<String,String> pinned=new HashMap<>();
        try(BufferedReader r=new BufferedReader(new InputStreamReader(list,StandardCharsets.UTF_8))){
            for(String s;(s=r.readLine())!=null;)pinned.put(s.substring(65),s.substring(0,64));
        }
        Set<String> names=new HashSet<>();
        TreeMap<String,String> files=new TreeMap<>();
        int count=0,left=64000000;
        try(ZipInputStream zip=new ZipInputStream(new ByteArrayInputStream(bytes))){
            byte[] buf=new byte[32768];
            for(ZipEntry e;(e=zip.getNextEntry())!=null;){
                String name=e.getName();
                if(!names.add(name)||names.size()>400||e.isDirectory())throw new IOException();
                String expected=pinned.remove(name);
                if(expected==null){
                    if(!name.matches("src/main/java/fr/mybabyphone/app/[A-Za-z0-9_]{1,100}\\.kt"))throw new IOException();
                    count++;
                }
                MessageDigest md=MessageDigest.getInstance("SHA-256");
                for(int n;(n=zip.read(buf))!=-1;){
                    if((left-=n)<0)throw new IOException();
                    md.update(buf,0,n);
                }
                String h=String.format(Locale.ROOT,"%064x",new java.math.BigInteger(1,md.digest()));
                if(expected!=null&&!expected.equals(h))throw new IOException();
                files.put(name,h);
            }
        }
        if(!pinned.isEmpty()||count==0)throw new IOException();
        return hash(new ByteArrayInputStream(files.toString().getBytes(StandardCharsets.UTF_8)));
    }
    static int next(long installed,long saved)throws IOException {
        long last=Math.max(82,Math.max(installed,saved));
        if(last>=2100000000L)throw new IOException();
        return (int)last+1;
    }
    static String version(long code){return "0.9."+(code-38);}
}
