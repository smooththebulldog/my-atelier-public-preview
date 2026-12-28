package fr.atelier.mobile;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.Comparator;
import java.util.Locale;
import java.util.stream.Stream;
import java.util.zip.*;

final class NativeEngineProbe {
    private static final String DEX_SHA="77f4927e68b2d4021f8e69e4083b3aa023b95517fd0d52a84e134c16723a8ba0";
    private NativeEngineProbe(){}
    static String test(Path tool,Path parent,InputStream input)throws Exception{
        Path root=Files.createTempDirectory(parent,"test-natif-");
        try{
            Path dex=root.resolve("classes.dex");
            ByteArrayOutputStream data=new ByteArrayOutputStream();
            byte[] buf=new byte[4096];int n;
            while((n=input.read(buf))!=-1) {
                if(data.size()+n>1024*1024)throw new IOException("DEX de démonstration trop grand");
                data.write(buf,0,n);
            }
            byte[] dexBytes=data.toByteArray();
            if(!DEX_SHA.equals(digest(dexBytes)))throw new IOException("Empreinte du DEX de démonstration différente");
            Files.write(dex,dexBytes);
            Path values=Files.createDirectories(root.resolve("res/values"));
            Files.write(values.resolve("probe.xml"),"<resources><string name=\"probe\">Atelier</string></resources>".getBytes(StandardCharsets.UTF_8));
            Path mf=root.resolve("AndroidManifest.xml");
            Files.write(mf,"<manifest package=\"fr.atelier.nativeprobe\"><application/></manifest>".getBytes(StandardCharsets.UTF_8));
            Path apk=root.resolve("preuve.apk");
            EmbeddedResourceBuild.assemble(tool,null,mf,root.resolve("res"),dex,root,apk);
            try(ZipFile proof=new ZipFile(apk.toFile())){
                ZipEntry packaged=proof.getEntry("classes.dex");
                if(proof.getEntry("AndroidManifest.xml")==null||proof.getEntry("resources.arsc")==null||
                    packaged==null||packaged.getSize()!=dexBytes.length)
                    throw new IOException("APK de démonstration incomplet");
                byte[] bundled=new byte[dexBytes.length];
                try(DataInputStream d=new DataInputStream(proof.getInputStream(packaged))){d.readFully(bundled);if(d.read()!=-1)throw new IOException("DEX surdimensionné");}
                if(!DEX_SHA.equals(digest(bundled)))throw new IOException("DEX différent dans l’APK");
            }
            return "OK — AAPT2 : ressources compilées.\nOK — APK de démonstration assemblé sans Termux.\nOK — DEX identique à la référence.\nAucun APK de démonstration installé ni publié.";
        }finally{
            try(Stream<Path> files=Files.walk(root)){
                for(Path p:files.sorted(Comparator.reverseOrder()).toArray(Path[]::new))Files.deleteIfExists(p);
            }
        }
    }
    private static String digest(byte[] raw)throws NoSuchAlgorithmException{
        StringBuilder s=new StringBuilder();for(byte b:MessageDigest.getInstance("SHA-256").digest(raw))s.append(String.format(Locale.ROOT,"%02x",b&255));return s.toString();
    }
    public static void main(String[] args)throws Exception{
        try(InputStream in=Files.newInputStream(Paths.get(args[2]))){System.out.println(test(Paths.get(args[0]),Paths.get(args[1]),in));}
    }
}
