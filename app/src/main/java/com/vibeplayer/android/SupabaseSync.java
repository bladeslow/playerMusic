package com.vibeplayer.android;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Optional cloud mirror. SharedPreferences remains the local source of truth. */
public final class SupabaseSync {
    // Fill with the project's URL and sb_publishable_... key before enabling cloud sync.
    public static final String PROJECT_URL = "https://zrjspqpmgwxfzoqebxkw.supabase.co";
    public static final String PUBLISHABLE_KEY = "PASTE_SB_PUBLISHABLE_KEY_HERE";
    private final Context context;
    private final SharedPreferences prefs;
    public SupabaseSync(Context c){context=c.getApplicationContext();prefs=context.getSharedPreferences("vibeplayer",Context.MODE_PRIVATE);}
    public boolean isConfigured(){return PUBLISHABLE_KEY.startsWith("sb_publishable_");}
    public String sync(ArrayList<Track> tracks, Map<String,ArrayList<String>> playlists) throws Exception {
        if(!isConfigured())throw new IllegalStateException("Не указан Publishable key Supabase. Добавь его в SupabaseSync.java.");
        String token=prefs.getString("supabase_access_token",null), user=prefs.getString("supabase_user_id",null);
        if(token==null||user==null){JSONObject auth=new JSONObject();auth.put("data",new JSONObject());JSONObject signed=request("POST","/auth/v1/signup",auth.toString(),null);token=signed.optString("access_token",null);JSONObject u=signed.optJSONObject("user");if(token==null||u==null)throw new IOException("Supabase не вернул токен пользователя. Проверь Anonymous Sign-Ins в Auth settings.");user=u.getString("id");prefs.edit().putString("supabase_access_token",token).putString("supabase_user_id",user).apply();}
        int count=0;
        for(Track t:tracks){String id=UUID.nameUUIDFromBytes((user+"|"+t.uri).getBytes(StandardCharsets.UTF_8)).toString();JSONObject o=new JSONObject();o.put("id",id);o.put("user_id",user);o.put("title",t.name);o.put("artist",JSONObject.NULL);o.put("album",JSONObject.NULL);o.put("duration",0);o.put("file_name",t.name);o.put("file_hash",Integer.toHexString(t.uri.hashCode()));request("POST","/rest/v1/tracks?on_conflict=id",o.toString(),token);count++;}
        for(String name:playlists.keySet()){String pid=UUID.nameUUIDFromBytes((user+"|playlist|"+name).getBytes(StandardCharsets.UTF_8)).toString();JSONObject p=new JSONObject();p.put("id",pid);p.put("user_id",user);p.put("name",name);request("POST","/rest/v1/playlists?on_conflict=id",p.toString(),token);
            ArrayList<String> ids=playlists.get(name);for(int i=0;i<ids.size();i++){String uri=ids.get(i);String tid=UUID.nameUUIDFromBytes((user+"|"+uri).getBytes(StandardCharsets.UTF_8)).toString();JSONObject link=new JSONObject();link.put("id",UUID.nameUUIDFromBytes((pid+"|"+tid).getBytes(StandardCharsets.UTF_8)).toString());link.put("playlist_id",pid);link.put("track_id",tid);link.put("position",i);request("POST","/rest/v1/playlist_tracks?on_conflict=id",link.toString(),token);}}
        return "В Supabase отправлено треков: "+count+". Плейлистов: "+playlists.size()+". Локальные данные сохранены.";
    }
    private JSONObject request(String method,String path,String body,String token)throws Exception{URL url=new URL(PROJECT_URL+path);HttpURLConnection c=(HttpURLConnection)url.openConnection();c.setRequestMethod(method);c.setConnectTimeout(10000);c.setReadTimeout(15000);c.setRequestProperty("apikey",PUBLISHABLE_KEY);c.setRequestProperty("Authorization","Bearer "+(token==null?PUBLISHABLE_KEY:token));c.setRequestProperty("Content-Type","application/json");c.setRequestProperty("Prefer","resolution=merge-duplicates,return=representation");if(body!=null){c.setDoOutput(true);try(OutputStream o=c.getOutputStream()){o.write(body.getBytes(StandardCharsets.UTF_8));}}int code=c.getResponseCode();InputStream in=code>=200&&code<300?c.getInputStream():c.getErrorStream();ByteArrayOutputStream out=new ByteArrayOutputStream();if(in!=null){byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1)out.write(b,0,n);in.close();}String response=out.toString("UTF-8");if(code<200||code>=300)throw new IOException("Supabase HTTP "+code+": "+response);if(response.trim().startsWith("{"))return new JSONObject(response);return new JSONObject();}
}
