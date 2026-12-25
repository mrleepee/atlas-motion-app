package dev.three2four.atlas;
import android.content.*; import android.database.*; import android.database.sqlite.*; import android.security.keystore.*;
import java.util.*; import java.io.*; import java.nio.charset.StandardCharsets; import java.security.*; import javax.crypto.*; import javax.crypto.spec.*; import org.json.*;
/** Only the coarse expiration day, sequence, and ciphertext length are visible without the key. */
final class Journal extends SQLiteOpenHelper {
 private static Journal db; static synchronized Journal get(Context c){if(db==null)db=new Journal(c.getApplicationContext());return db;}
 private Journal(Context c){super(c,"atlas-1.db",null,1);}
 public void onCreate(SQLiteDatabase d){d.execSQL("CREATE TABLE entry(id INTEGER PRIMARY KEY, day INTEGER NOT NULL, envelope BLOB NOT NULL)");d.execSQL("CREATE INDEX retention ON entry(day)");}
 public void onUpgrade(SQLiteDatabase d,int old,int now){throw new IllegalStateException("Unsupported schema");}
 static final String ALIAS="dev.three2four.atlas.v1"; static final long DAY=86400000L;
 /** History is kept until the person deletes it (0.1.3; earlier builds kept 30 days). */
 synchronized void expire(){}
 private SecretKey key(boolean create)throws Exception{KeyStore k=KeyStore.getInstance("AndroidKeyStore");k.load(null);
 if(k.containsAlias(ALIAS))return (SecretKey)k.getKey(ALIAS,null);
 if(!create || count()>0)throw new KeyStoreException("Recovery key unavailable");
 KeyGenerator g=KeyGenerator.getInstance("AES","AndroidKeyStore");
 g.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setKeySize(256).setBlockModes("GCM").setEncryptionPaddings("NoPadding").build());return g.generateKey();}
 synchronized long count(){return DatabaseUtils.queryNumEntries(getReadableDatabase(),"entry");}
 static byte[] aad(long day){return ("atlas-entry-v1:"+day).getBytes(StandardCharsets.UTF_8);}
 synchronized void add(JSONObject o)throws Exception{
 long day=System.currentTimeMillis()/DAY; Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key(true)); c.updateAAD(aad(day));
 byte[] iv=c.getIV(); if(iv.length!=12)throw new IOException("Unexpected IV size"); byte[] enc=c.doFinal(o.toString().getBytes(StandardCharsets.UTF_8));
 byte[] env=new byte[12+enc.length]; System.arraycopy(iv,0,env,0,12); System.arraycopy(enc,0,env,12,enc.length);
 ContentValues v=new ContentValues();v.put("day",day);v.put("envelope",env);getWritableDatabase().insertOrThrow("entry",null,v);}
 private static JSONObject open(SecretKey secret,long day,byte[] env)throws Exception{
 if(env.length<28)throw new IOException("Incomplete record");Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,secret,new GCMParameterSpec(128,env,0,12));c.updateAAD(aad(day));return new JSONObject(new String(c.doFinal(env,12,env.length-12),StandardCharsets.UTF_8));}
 synchronized ArrayList<JSONObject> latest(int n)throws Exception{ArrayList<JSONObject> list=new ArrayList<>();expire();
 try(Cursor r=getReadableDatabase().rawQuery("SELECT day,envelope FROM entry ORDER BY id DESC LIMIT ?",new String[]{String.valueOf(n)})){SecretKey s=null;while(r.moveToNext()){if(s==null)s=key(false);list.add(open(s,r.getLong(0),r.getBlob(1)));}}return list;}
 /** Every record with an id above afterId, oldest first, each tagged with its row id as "_id". */
 synchronized ArrayList<JSONObject> after(long afterId)throws Exception{ArrayList<JSONObject> list=new ArrayList<>();
 try(Cursor r=getReadableDatabase().rawQuery("SELECT id,day,envelope FROM entry WHERE id > ? ORDER BY id",new String[]{String.valueOf(afterId)})){SecretKey s=null;while(r.moveToNext()){if(s==null)s=key(false);list.add(open(s,r.getLong(1),r.getBlob(2)).put("_id",r.getLong(0)));}}return list;}
 /** The newest record the recorder wrote, skipping journeys added on screen; null if there is none. */
 synchronized JSONObject latestRecorded()throws Exception{
 try(Cursor r=getReadableDatabase().rawQuery("SELECT day,envelope FROM entry ORDER BY id DESC",null)){SecretKey s=null;while(r.moveToNext()){if(s==null)s=key(false);JSONObject o=open(s,r.getLong(0),r.getBlob(1));if(!Journey.about(o.optString("kind")))return o;}}return null;}
 /** Deletes one record and returns the highest id left. SQLite may hand the deleted id out again. */
 synchronized long remove(long id){getWritableDatabase().delete("entry","id = ?",new String[]{String.valueOf(id)});return DatabaseUtils.longForQuery(getReadableDatabase(),"SELECT COALESCE(MAX(id),0) FROM entry",null);}
 synchronized void erase()throws Exception{KeyStore k=KeyStore.getInstance("AndroidKeyStore");k.load(null);if(k.containsAlias(ALIAS))k.deleteEntry(ALIAS);getWritableDatabase().delete("entry",null,null);}
/** ATLAS001 | 16-byte salt | 12-byte IV | AES-256-GCM ciphertext+tag; header is AAD. */
 synchronized void export(OutputStream dest,char[] pass)throws Exception{
 expire();byte[] header=new byte[36];new SecureRandom().nextBytes(header);System.arraycopy("ATLAS001".getBytes(StandardCharsets.US_ASCII),0,header,0,8);
 PBEKeySpec spec=new PBEKeySpec(pass,Arrays.copyOfRange(header,8,24),600000,256);
 byte[] derived;try{derived=SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();}finally{spec.clearPassword();}
 Cipher enc=Cipher.getInstance("AES/GCM/NoPadding");try{enc.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(derived,"AES"),new GCMParameterSpec(128,header,24,12));}finally{Arrays.fill(derived,(byte)0);}
 enc.updateAAD(header); dest.write(header);try(Cursor r=getReadableDatabase().rawQuery("SELECT day,envelope FROM entry ORDER BY id",null)){
 SecretKey s=null;while(r.moveToNext()){if(s==null)s=key(false);byte[] part=enc.update((open(s,r.getLong(0),r.getBlob(1)).toString()+"\n").getBytes(StandardCharsets.UTF_8));if(part!=null)dest.write(part);}dest.write(enc.doFinal());dest.flush();}}
}
