package com.vibeplayer.android;

import android.net.Uri;
import org.json.JSONObject;

public final class Track {
    public final String uri;
    public final String name;
    public final String mime;
    public Track(String uri, String name, String mime) { this.uri=uri; this.name=name; this.mime=mime==null?"audio/*":mime; }
    public Uri getUri() { return Uri.parse(uri); }
    public JSONObject toJson() { JSONObject o=new JSONObject(); try{o.put("uri",uri);o.put("name",name);o.put("mime",mime);}catch(Exception ignored){} return o; }
    public static Track fromJson(JSONObject o) { return new Track(o.optString("uri"),o.optString("name","Аудиофайл"),o.optString("mime","audio/*")); }
    @Override public String toString(){return name;}
}
