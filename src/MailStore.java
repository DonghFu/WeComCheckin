package io.github.donghfu.checkin;

import android.content.*;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.security.KeyStore;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

final class MailStore {
    private static final String ALIAS="checkin.mail.v1";
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("mail",Context.MODE_PRIVATE);}
    private static synchronized SecretKey key(boolean create)throws Exception{
        KeyStore store=KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        SecretKey existing=(SecretKey)store.getKey(ALIAS,null);
        if(existing!=null)return existing;
        if(!create)throw new IllegalStateException();
        KeyGenerator gen=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build());
        return gen.generateKey();
    }
    // Store only the encrypted delivery number. Bind it to this QQ session.
    static String protectTarget(String session,String number)throws Exception{
        if(session.isEmpty() || !ReplyRules.validTarget(number))throw new IllegalArgumentException();
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE,key(true));
        cipher.updateAAD(("qq-push:"+session).getBytes(StandardCharsets.UTF_8));
        return Base64.encodeToString(cipher.getIV(),Base64.NO_WRAP)+"."+
            Base64.encodeToString(cipher.doFinal(number.getBytes(StandardCharsets.US_ASCII)),Base64.NO_WRAP);
    }
    static String target(String session,String encrypted)throws Exception{
        int split=encrypted.indexOf('.');
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,key(false),new GCMParameterSpec(128,
            Base64.decode(encrypted.substring(0,split),Base64.NO_WRAP)));
        cipher.updateAAD(("qq-push:"+session).getBytes(StandardCharsets.UTF_8));
        return new String(cipher.doFinal(Base64.decode(encrypted.substring(split+1),Base64.NO_WRAP)),StandardCharsets.US_ASCII);
    }
    static void save(Context c,Mail.Account a,boolean enabled)throws Exception{
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE,key(true));
        byte[] plain=(a.from+"\n"+a.to+"\n"+a.password).getBytes(StandardCharsets.UTF_8);
        byte[] data;
        try{data=cipher.doFinal(plain);}finally{Arrays.fill(plain,(byte)0);}
        if(!prefs(c).edit().putString("iv",Base64.encodeToString(cipher.getIV(),Base64.NO_WRAP))
            .putString("account",Base64.encodeToString(data,Base64.NO_WRAP))
            .putString("revision",UUID.randomUUID().toString()).putBoolean("enabled",enabled)
            .remove("delivery").commit())throw new IllegalStateException();
    }
    static Mail.Account read(Context c)throws Exception{
        SharedPreferences p=prefs(c);
        if(!p.contains("account"))return null;
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,key(false),new GCMParameterSpec(128,Base64.decode(p.getString("iv",""),Base64.NO_WRAP)));
        byte[] plain=cipher.doFinal(Base64.decode(p.getString("account",""),Base64.NO_WRAP));
        try{
            String[] parts=new String(plain,StandardCharsets.UTF_8).split("\n",3);
            return new Mail.Account(parts[0],parts[1],parts[2]);
        }finally{Arrays.fill(plain,(byte)0);}
    }
    static void clear(Context c)throws Exception{
        if(!prefs(c).edit().clear().commit())throw new IllegalStateException();
        KeyStore store=KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        store.deleteEntry(ALIAS);
    }
    static String summary(Context c){
        SharedPreferences p=prefs(c);
        String mode=p.getBoolean("enabled",false)?"已开启 · 成功、失败和待确认":"自动通知已关闭";
        return p.contains("delivery")?mode+"\n"+p.getString("delivery",""):mode;
    }
}
