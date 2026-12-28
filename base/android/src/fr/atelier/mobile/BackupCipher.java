package fr.atelier.mobile;

import java.io.*;
import java.security.*;
import java.util.Arrays;
import javax.crypto.*;
import javax.crypto.spec.*;

final class BackupCipher {
    private static final int MAGIC=0x41414d01, LIMIT=8*1024*1024;
    private static Cipher cipher(int mode,char[] password,byte[] salt,byte[] nonce)throws GeneralSecurityException {
        if(password.length<12 || password.length>256)throw new GeneralSecurityException();
        PBEKeySpec spec=new PBEKeySpec(password,salt,600000,256);
        try{
            byte[] key=SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            try{
                Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
                c.init(mode,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,nonce));
                c.updateAAD(new byte[]{65,65,77,1});
                return c;
            }finally{Arrays.fill(key,(byte)0);}
        }finally{spec.clearPassword();}
    }
    static byte[] seal(byte[] plain,char[] password)throws Exception{
        if(plain.length>LIMIT)throw new IOException();
        SecureRandom random=new SecureRandom();
        byte[] salt=new byte[16],nonce=new byte[12];
        random.nextBytes(salt);random.nextBytes(nonce);
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        DataOutputStream out=new DataOutputStream(bytes);
        out.writeInt(MAGIC);out.write(salt);out.write(nonce);
        out.write(cipher(Cipher.ENCRYPT_MODE,password,salt,nonce).doFinal(plain));
        return bytes.toByteArray();
    }
    static byte[] open(InputStream input,char[] password)throws Exception{
        DataInputStream in=new DataInputStream(input);
        if(in.readInt()!=MAGIC)throw new IOException();
        byte[] salt=new byte[16],nonce=new byte[12];
        in.readFully(salt);in.readFully(nonce);
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        byte[] buf=new byte[16384];
        for(int n;(n=in.read(buf))!=-1;){
            if(bytes.size()+n>LIMIT+16)throw new IOException();
            bytes.write(buf,0,n);
        }
        if(bytes.size()<16)throw new IOException();
        return cipher(Cipher.DECRYPT_MODE,password,salt,nonce).doFinal(bytes.toByteArray());
    }
}
