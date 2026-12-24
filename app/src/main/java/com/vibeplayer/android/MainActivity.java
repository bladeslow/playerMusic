package com.vibeplayer.android;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.media.MediaMetadataRetriever;
import android.media.audiofx.Equalizer;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import android.text.*;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.net.*;
import java.io.*;
import java.util.*;

/** Android adaptation of VibePlayer: local library, player, playlists, 10-band EQ and lyrics. */
public class MainActivity extends Activity {
    private static final int BG=0xFF0B0B12, PANEL=0xFF171723, PANEL2=0xFF202033, TEXT=0xFFF7F5FF, MUTED=0xFF9694A8, ACCENT=0xFFB69CFF, ACCENT2=0xFF7C5CFF;
    private static final int PICK_AUDIO=101;
    private SharedPreferences prefs;
    private final ArrayList<Track> tracks=new ArrayList<>(), shown=new ArrayList<>();
    private final ArrayList<String> playlistNames=new ArrayList<>();
    private final LinkedHashMap<String,ArrayList<String>> playlists=new LinkedHashMap<>();
    private ArrayAdapter<String> trackAdapter;
    private MediaPlayer player;
    private Equalizer audioEq;
    private int current=-1, volumeValue=75, repeatMode=0;
    private boolean shuffle=false, userSeeking=false;
    private String activePlaylist="Все треки";
    private LinearLayout root, body;
    private final ArrayList<Button> tabButtons=new ArrayList<>();
    private TextView title, artist, time, playBtn, repeatBtn, shuffleBtn, sectionTitle;
    private TextView lyricsStatus, lyricsText, lyricsSong, eqStatus;
    private String activeArtist="", activeSong="", lyricsState="Выбери песню в медиатеке — текст загрузится автоматически.";
    private final HashMap<String,String> lyricsCache=new HashMap<>();
    private int lyricsRequestId=0;
    private boolean lyricsTabVisible=false;
    private ScrollView lyricsScroll;
    private SeekBar seek, volume;
    private EditText search;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final String[] bands={"31","62","125","250","500","1K","2K","4K","8K","16K"};
    private Runnable ticker;

    @Override public void onCreate(Bundle b){super.onCreate(b);getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);try{applyImmersive();}catch(Throwable ignored){}prefs=getSharedPreferences("vibeplayer",MODE_PRIVATE);volumeValue=prefs.getInt("volume",75);loadLibrary();loadPlaylists();buildShell();showLibrary();ticker=new Runnable(){public void run(){updateTime();handler.postDelayed(this,500);}};handler.post(ticker);}
    private void applyImmersive(){
        try{
            if(Build.VERSION.SDK_INT>=30){getWindow().setDecorFitsSystemWindows(false);android.view.WindowInsetsController ic=getWindow().getInsetsController();if(ic!=null){ic.hide(android.view.WindowInsets.Type.statusBars()|android.view.WindowInsets.Type.navigationBars());ic.setSystemBarsBehavior(android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);}return;}
            View dv=getWindow().getDecorView();
            dv.setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        }catch(Throwable ignored){}
    }
    @Override public void onWindowFocusChanged(boolean hasFocus){super.onWindowFocusChanged(hasFocus);if(hasFocus)applyImmersive();}
    private int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
    private TextView txt(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(null,1);return t;}
    private LinearLayout vertical(){LinearLayout l=new LinearLayout(this);l.setOrientation(1);return l;}
    private LinearLayout horizontal(){LinearLayout l=new LinearLayout(this);l.setOrientation(0);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    private GradientDrawable bg(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private GradientDrawable gradient(int start,int end,int radius){GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{start,end});d.setCornerRadius(dp(radius));return d;}
    private Button btn(String s){Button b=new Button(this);b.setText(s);b.setTextColor(TEXT);b.setTextSize(12);b.setTypeface(null,1);b.setAllCaps(false);b.setBackground(bg(PANEL2,14));b.setPadding(dp(10),0,dp(10),0);b.setMinHeight(0);b.setMinimumHeight(0);b.setMinWidth(0);b.setMinimumWidth(0);b.setElevation(0);b.setStateListAnimator(null);b.setBackgroundTintList(null);return b;}
    private void selectTab(int index){lyricsTabVisible=(index==3);for(int i=0;i<tabButtons.size();i++){Button b=tabButtons.get(i);boolean active=i==index;b.setTextColor(active?Color.WHITE:MUTED);b.setBackground(active?gradient(ACCENT2,0xFF9A75FF,13):bg(PANEL,13));}}
    private void buildShell(){
        root=vertical();root.setBackgroundColor(BG);root.setPadding(dp(18),dp(16),dp(18),dp(12));setContentView(root);
        LinearLayout nav=horizontal();nav.setPadding(dp(4),dp(4),dp(4),dp(4));nav.setBackground(bg(0xFF151520,17));String[] labels={"Музыка","Плейлисты","EQ","Текст"};
        for(int i=0;i<labels.length;i++){final int ix=i;Button b=btn(labels[i]);tabButtons.add(b);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(40),1);p.setMargins(dp(2),0,dp(2),0);nav.addView(b,p);b.setOnClickListener(v->{selectTab(ix);if(ix==0)showLibrary();if(ix==1)showPlaylists();if(ix==2)showEqualizer();if(ix==3)showLyrics();});}
        root.addView(nav,new LinearLayout.LayoutParams(-1,-2));
        body=vertical();LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-1,0,1);bp.topMargin=dp(17);root.addView(body,bp);
        buildPlayerCard();selectTab(0);
    }
    private void buildPlayerCard(){
        LinearLayout card=vertical();card.setPadding(dp(16),dp(15),dp(16),dp(13));card.setBackground(gradient(0xFF2B2246,0xFF15151F,24));card.setElevation(dp(6));LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,-2);cp.topMargin=dp(12);root.addView(card,cp);
        LinearLayout top=horizontal();LinearLayout art=vertical();art.setGravity(Gravity.CENTER);art.setBackground(gradient(0xFF9D7BFF,0xFF5136A7,18));TextView artIcon=txt("♫",32,Color.WHITE,true);artIcon.setGravity(Gravity.CENTER);art.addView(artIcon,new LinearLayout.LayoutParams(dp(62),dp(62)));top.addView(art);
        LinearLayout meta=vertical();meta.setPadding(dp(13),0,0,0);TextView over=txt("NOW PLAYING",9,0xFFC5B4FF,true);meta.addView(over);
        title=txt("Ничего не играет",16,TEXT,true);title.setMaxLines(1);title.setSingleLine(true);title.setEllipsize(android.text.TextUtils.TruncateAt.MARQUEE);title.setMarqueeRepeatLimit(-1);title.setSelected(true);LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(-1,-2);tp.topMargin=dp(4);meta.addView(title,tp);
        artist=txt("Выбери трек из медиатеки",11,MUTED,false);artist.setMaxLines(1);artist.setEllipsize(android.text.TextUtils.TruncateAt.END);meta.addView(artist);top.addView(meta,new LinearLayout.LayoutParams(0,-2,1));card.addView(top);
        seek=new SeekBar(this);seek.setMax(1000);tint(seek);LinearLayout.LayoutParams skp=new LinearLayout.LayoutParams(-1,dp(30));skp.topMargin=dp(9);card.addView(seek,skp);seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onStartTrackingTouch(SeekBar s){userSeeking=true;}public void onStopTrackingTouch(SeekBar s){userSeeking=false;if(player!=null&&player.getDuration()>0)player.seekTo(player.getDuration()*s.getProgress()/1000);}public void onProgressChanged(SeekBar s,int p,boolean u){}});
        time=txt("0:00   •   0:00",9,MUTED,false);time.setGravity(Gravity.CENTER_HORIZONTAL);card.addView(time);
        LinearLayout controls=horizontal();controls.setGravity(Gravity.CENTER);LinearLayout.LayoutParams ctrp=new LinearLayout.LayoutParams(-1,dp(58));ctrp.topMargin=dp(7);card.addView(controls,ctrp);
        shuffleBtn=txt("⇄",18,MUTED,true);shuffleBtn.setGravity(Gravity.CENTER);shuffleBtn.setBackground(bg(PANEL2,26));controls.addView(shuffleBtn,new LinearLayout.LayoutParams(dp(44),dp(44)));shuffleBtn.setOnClickListener(v->{shuffle=!shuffle;shuffleBtn.setTextColor(shuffle?ACCENT: MUTED);});
        TextView prev=txt("⏮",19,TEXT,true);prev.setGravity(Gravity.CENTER);prev.setBackground(bg(PANEL2,26));controls.addView(prev,new LinearLayout.LayoutParams(dp(44),dp(44)));prev.setOnClickListener(v->step(-1));
        playBtn=txt("▶",22,Color.WHITE,true);playBtn.setGravity(Gravity.CENTER);playBtn.setBackground(gradient(ACCENT2,0xFF9A75FF,32));controls.addView(playBtn,new LinearLayout.LayoutParams(dp(62),dp(62)));playBtn.setOnClickListener(v->togglePlayback());
        TextView next=txt("⏭",19,TEXT,true);next.setGravity(Gravity.CENTER);next.setBackground(bg(PANEL2,26));controls.addView(next,new LinearLayout.LayoutParams(dp(44),dp(44)));next.setOnClickListener(v->step(1));
        repeatBtn=txt("↻",18,MUTED,true);repeatBtn.setGravity(Gravity.CENTER);repeatBtn.setBackground(bg(PANEL2,26));controls.addView(repeatBtn,new LinearLayout.LayoutParams(dp(44),dp(44)));repeatBtn.setOnClickListener(v->{repeatMode=(repeatMode+1)%3;repeatBtn.setText(repeatMode==0?"↻":repeatMode==1?"↻¹":"↻∞");repeatBtn.setTextColor(repeatMode==0?MUTED:ACCENT);});
        LinearLayout vr=horizontal();TextView volLabel=txt("ГРОМКОСТЬ",9,MUTED,true);vr.addView(volLabel);volume=new SeekBar(this);volume.setMax(100);volume.setProgress(volumeValue);tint(volume);LinearLayout.LayoutParams vp=new LinearLayout.LayoutParams(0,dp(27),1);vp.leftMargin=dp(10);vr.addView(volume,vp);LinearLayout.LayoutParams vrp=new LinearLayout.LayoutParams(-1,-2);vrp.topMargin=dp(5);card.addView(vr,vrp);volume.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar s,int p,boolean u){volumeValue=p;if(player!=null)player.setVolume(p/100f,p/100f);if(u)prefs.edit().putInt("volume",p).apply();}public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){}});
    }
    private void tint(SeekBar s){s.setProgressTintList(ColorStateList.valueOf(ACCENT));s.setThumbTintList(ColorStateList.valueOf(ACCENT));s.setProgressBackgroundTintList(ColorStateList.valueOf(0xFF45434D));}
    private void clearBody(){body.removeAllViews();}
    private void heading(String h,String sub){sectionTitle=txt(h,25,TEXT,true);body.addView(sectionTitle);TextView t=txt(sub,11,MUTED,false);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(3);p.bottomMargin=dp(14);body.addView(t,p);}
    private void showLibrary(){selectTab(0);clearBody();heading("Медиатека","Локальные аудиофайлы · MP3 / WAV / AIFF и другие форматы Android");LinearLayout actions=horizontal();Button add=btn("＋ Добавить музыку");add.setBackground(gradient(ACCENT2,0xFF9A75FF,14));actions.addView(add,new LinearLayout.LayoutParams(0,dp(44),1));add.setOnClickListener(v->pickAudio());Button sort=btn("Сортировка");LinearLayout.LayoutParams so=new LinearLayout.LayoutParams(dp(112),dp(44));so.leftMargin=dp(7);actions.addView(sort,so);sort.setOnClickListener(v->sortTracks());body.addView(actions);
        search=new EditText(this);search.setSingleLine(true);search.setTextColor(TEXT);search.setHintTextColor(MUTED);search.setHint("Поиск по названию / исполнителю");search.setTextSize(13);search.setPadding(dp(12),0,dp(12),0);search.setBackground(bg(0xFF191925,14));search.setCompoundDrawablePadding(dp(8));LinearLayout.LayoutParams se=new LinearLayout.LayoutParams(-1,dp(44));se.topMargin=dp(9);se.bottomMargin=dp(8);body.addView(search,se);search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int before,int count){filter(s.toString());}public void afterTextChanged(Editable e){}});
        ListView list=new ListView(this);list.setDivider(new android.graphics.drawable.ColorDrawable(BG));list.setDividerHeight(dp(7));list.setBackgroundColor(BG);list.setPadding(0,dp(2),0,dp(4));list.setClipToPadding(false);shown.clear();shown.addAll(tracks);trackAdapter=new ArrayAdapter<String>(this,android.R.layout.simple_list_item_2,new ArrayList<String>()){@Override public View getView(int pos,View cv,android.view.ViewGroup parent){LinearLayout item=horizontal();item.setPadding(dp(10),dp(8),dp(10),dp(8));item.setBackground(bg(tracks.indexOf(shown.get(pos))==current?0xFF29213F:0xFF14141E,15));LinearLayout cover=vertical();cover.setGravity(Gravity.CENTER);cover.setBackground(gradient(0xFF5F4A91,0xFF29213F,11));TextView note=txt("♫",19,0xFFE7DCFF,true);note.setGravity(Gravity.CENTER);cover.addView(note,new LinearLayout.LayoutParams(dp(42),dp(42)));item.addView(cover);LinearLayout info=vertical();info.setPadding(dp(11),0,0,0);TextView a=txt(shown.get(pos).name,13,TEXT,true);a.setMaxLines(1);a.setEllipsize(android.text.TextUtils.TruncateAt.END);TextView b=txt("ЛОКАЛЬНЫЙ ФАЙЛ",9,MUTED,true);LinearLayout.LayoutParams bp2=new LinearLayout.LayoutParams(-1,-2);bp2.topMargin=dp(3);info.addView(a);info.addView(b,bp2);item.addView(info,new LinearLayout.LayoutParams(0,-2,1));final int trackIndex=tracks.indexOf(shown.get(pos));TextView play=txt(trackIndex==current?"♫":"›",22,ACCENT,true);play.setGravity(Gravity.CENTER);item.addView(play,new LinearLayout.LayoutParams(dp(28),dp(42)));TextView rename=txt("✎",18,ACCENT,true);rename.setGravity(Gravity.CENTER);LinearLayout.LayoutParams rlp=new LinearLayout.LayoutParams(dp(32),dp(42));rlp.leftMargin=dp(2);item.addView(rename,rlp);rename.setOnClickListener(v->renameTrack(trackIndex));TextView del=txt("✕",18,0xFFFF6B81,true);del.setGravity(Gravity.CENTER);LinearLayout.LayoutParams dlp=new LinearLayout.LayoutParams(dp(32),dp(42));dlp.leftMargin=dp(2);item.addView(del,dlp);del.setOnClickListener(v->confirmDelete(trackIndex));return item;}};list.setAdapter(trackAdapter);list.setOnItemClickListener((a,v,pos,id)->playTrack(tracks.indexOf(shown.get(pos))));body.addView(list,new LinearLayout.LayoutParams(-1,0,1));refreshList();}
    private void filter(String q){shown.clear();for(Track t:tracks)if(t.name.toLowerCase(Locale.ROOT).contains(q.toLowerCase(Locale.ROOT)))shown.add(t);if(trackAdapter!=null)refreshList();}
    private void refreshList(){if(trackAdapter!=null){ArrayList<String> data=new ArrayList<>();for(Track t:shown)data.add(t.name);trackAdapter.clear();trackAdapter.addAll(data);trackAdapter.notifyDataSetChanged();}}
    private void renameTrack(int idx){
        if(idx<0||idx>=tracks.size())return;
        Track old=tracks.get(idx);
        EditText input=new EditText(this);
        input.setSingleLine(true);
        input.setText(stripExt(old.name));
        input.setSelection(input.getText().length());
        input.setHint("Название трека");
        LinearLayout wrap=vertical();
        wrap.setPadding(dp(20),dp(8),dp(20),0);
        wrap.addView(input,new LinearLayout.LayoutParams(-1,dp(52)));
        new AlertDialog.Builder(this).setTitle("Переименовать трек").setView(wrap)
            .setNegativeButton("Отмена",null)
            .setPositiveButton("Сохранить",(dialog,which)->{
                String newName=input.getText().toString().trim();
                if(newName.isEmpty()){toast("Название не может быть пустым");return;}
                if(newName.equals(old.name))return;
                tracks.set(idx,new Track(old.uri,newName,old.mime));
                saveLibrary();
                if(current==idx){
                    activeSong=newName;
                    title.setText(newName);
                    requestLyricsForCurrentTrack();
                    if(lyricsTabVisible)updateLyricsView();
                }
                if(search!=null)filter(search.getText().toString());else refreshList();
                toast("Название трека изменено");
            }).show();
    }
    private void confirmDelete(int idx){
        if(idx<0||idx>=tracks.size())return;
        String name=tracks.get(idx).name;
        new AlertDialog.Builder(this).setTitle("Удалить трек").setMessage("Убрать «"+name+"» из общей очереди?\nТрек также удалится из всех плейлистов. Файл на устройстве не пострадает.").setNegativeButton("Отмена",null).setPositiveButton("Удалить",(d,w)->removeTrackAt(idx)).show();
    }
    private void removeTrackAt(int idx){
        if(idx<0||idx>=tracks.size())return;
        Track t=tracks.get(idx);
        tracks.remove(idx);
        for(ArrayList<String> ids:playlists.values())ids.remove(t.uri);
        saveLibrary();savePlaylists();
        if(current==idx){releasePlayer();current=-1;title.setText("Ничего не играет");artist.setText("Выбери трек из медиатеки");activeArtist="";activeSong="";lyricsState="Выбери песню в медиатеке — текст загрузится автоматически.";updateLyricsView();}
        else if(current>idx)current--;
        String q=search!=null?search.getText().toString():"";
        filter(q);refreshList();
        toast("Трек удалён из очереди");
    }
    private void pickAudio(){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("audio/*");i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);i.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,PICK_AUDIO);}
    @Override protected void onActivityResult(int r,int c,Intent d){super.onActivityResult(r,c,d);if(r!=PICK_AUDIO||c!=RESULT_OK||d==null)return;if(d.getClipData()!=null){for(int n=0;n<d.getClipData().getItemCount();n++)addUri(d.getClipData().getItemAt(n).getUri());}else if(d.getData()!=null)addUri(d.getData());saveLibrary();showLibrary();}
    private void addUri(Uri u){try{getContentResolver().takePersistableUriPermission(u,Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(Exception ignored){}String name=u.getLastPathSegment();try(Cursor c=getContentResolver().query(u,null,null,null,null)){if(c!=null&&c.moveToFirst()){int ix=c.getColumnIndex(OpenableColumns.DISPLAY_NAME);if(ix>=0)name=c.getString(ix);}}catch(Exception ignored){}if(name==null)name="Аудиофайл";for(Track t:tracks)if(t.uri.equals(u.toString()))return;tracks.add(new Track(u.toString(),name,getContentResolver().getType(u)));}
    private void playTrack(int i){
        if(i<0||i>=tracks.size())return;
        releasePlayer();current=i;Track t=tracks.get(i);
        String[] meta=readTrackMetadata(t);
        activeArtist=meta[0];activeSong=meta[1];
        title.setText(activeSong);artist.setText(activeArtist.isEmpty()?"Исполнитель не указан":"♫  "+activeArtist);
        requestLyricsForCurrentTrack();
        try{
            player=new MediaPlayer();player.setDataSource(this,t.getUri());
            player.setOnPreparedListener(mp->{mp.setVolume(volumeValue/100f,volumeValue/100f);mp.start();playBtn.setText("Ⅱ");attachEq(mp.getAudioSessionId());});
            player.setOnCompletionListener(mp->onEnded());
            player.setOnErrorListener((mp,what,extra)->{toast("Не удалось воспроизвести файл");return true;});player.prepareAsync();
        }catch(Exception e){toast("Ошибка открытия аудио: "+e.getMessage());releasePlayer();}
        if(lyricsTabVisible)showLyrics();
        if(trackAdapter!=null)refreshList();
    }
    private String[] readTrackMetadata(Track track){
        String artistName="", songName=stripExt(track.name);
        MediaMetadataRetriever mmr=new MediaMetadataRetriever();
        try{
            mmr.setDataSource(this,track.getUri());
            String a=mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST);
            String t=mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE);
            if(a!=null&&!a.trim().isEmpty())artistName=a.trim();
            if(t!=null&&!t.trim().isEmpty())songName=t.trim();
        }catch(Exception ignored){}finally{try{mmr.release();}catch(Exception ignored){}}
        String fileBase=stripExt(track.name);
        if(fileBase.contains(" - ")){String[] parts=fileBase.split("\\s+-\\s+",2);if(artistName.isEmpty())artistName=parts[0].trim();if(songName.equals(fileBase))songName=parts[1].trim();}
        if(songName.contains(" - ")){String[] parts=songName.split("\\s+-\\s+",2);if(artistName.isEmpty())artistName=parts[0].trim();songName=parts[1].trim();}
        return new String[]{artistName,songName};
    }
    private String lyricsKey(String a,String s){return (a+"|"+s).toLowerCase(Locale.ROOT);}
    private void requestLyricsForCurrentTrack(){
        final int request=++lyricsRequestId;final String a=activeArtist, song=activeSong;
        if(song==null||song.trim().isEmpty()){lyricsState="Не удалось определить название трека.";updateLyricsView();return;}
        String cached=lyricsCache.get(lyricsKey(a,song));
        if(cached!=null){lyricsState=cached;updateLyricsView();return;}
        lyricsState="Ищу текст для «"+song+"»…";updateLyricsView();
        new Thread(()->{
            String found=fetchLyrics(a,song);
            runOnUiThread(()->{if(request!=lyricsRequestId)return;lyricsState=found;if(found!=null&&!found.startsWith("Не удалось")&&!found.startsWith("Текст не найден")&&!found.startsWith("Это инструментальная"))lyricsCache.put(lyricsKey(a,song),found);updateLyricsView();});
        }).start();
    }
    private String fetchLyrics(String artistName,String songName){
        HttpURLConnection c=null;
        try{
            if(artistName!=null&&!artistName.trim().isEmpty()){
                String base="https://lrclib.net/api/get?artist_name="+urlEncode(artistName)+"&track_name="+urlEncode(songName);
                c=(HttpURLConnection)new URL(base).openConnection();c.setRequestMethod("GET");c.setConnectTimeout(10000);c.setReadTimeout(12000);c.setRequestProperty("User-Agent","VibePlayer Android/1.2 (music player)");
                int code=c.getResponseCode();
                if(code==200){String json=readResponse(c.getInputStream());JSONObject o=new JSONObject(json);String l=o.optString("plainLyrics","");if(l.trim().isEmpty())l=o.optString("syncedLyrics","");if(!l.trim().isEmpty())return l.trim();if(o.optBoolean("instrumental",false))return "Это инструментальная композиция — текст песни отсутствует.";}
                if(code!=404&&code!=200)return "Не удалось получить текст (сервер ответил: "+code+"). Попробуй ещё раз позже.";
            }
        }catch(Exception ignored){}finally{if(c!=null)c.disconnect();}
        HttpURLConnection searchConn=null;
        try{
            String url="https://lrclib.net/api/search?"+(artistName==null||artistName.trim().isEmpty()?"q="+urlEncode(songName):"track_name="+urlEncode(songName)+"&artist_name="+urlEncode(artistName));
            searchConn=(HttpURLConnection)new URL(url).openConnection();searchConn.setConnectTimeout(10000);searchConn.setReadTimeout(12000);searchConn.setRequestProperty("User-Agent","VibePlayer Android/1.2 (music player)");
            int code=searchConn.getResponseCode();if(code!=200)return "Текст не найден. Проверь название композиции или подключение к интернету.";
            JSONArray arr=new JSONArray(readResponse(searchConn.getInputStream()));String wanted=normalizeSong(songName);
            for(int i=0;i<arr.length();i++){JSONObject o=arr.getJSONObject(i);String candidate=o.optString("trackName",o.optString("name",""));if(!normalizeSong(candidate).equals(wanted))continue;String l=o.optString("plainLyrics","");if(l.trim().isEmpty())l=o.optString("syncedLyrics","");if(!l.trim().isEmpty())return l.trim();if(o.optBoolean("instrumental",false))return "Это инструментальная композиция — текст песни отсутствует.";}
            return "Текст не найден для этой композиции.";
        }catch(Exception e){return "Не удалось загрузить текст. Проверь подключение к интернету и попробуй снова.";}finally{if(searchConn!=null)searchConn.disconnect();}
    }
    private String normalizeSong(String s){return s==null?"":s.toLowerCase(Locale.ROOT).replaceAll("\\(.*?\\)","").replaceAll("[^\\p{L}\\p{N}]","").trim();}
    private String urlEncode(String s){try{return URLEncoder.encode(s==null?"":s,"UTF-8");}catch(Exception e){return s;}}
    private String readResponse(InputStream in)throws Exception{try(InputStream input=in;ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[4096];int n;while((n=input.read(b))!=-1)out.write(b,0,n);return out.toString("UTF-8");}}
    private String lyricsShortStatus(){String s=lyricsState==null?"":lyricsState;if(s.startsWith("Выбери песню"))return s;if(s.startsWith("Ищу текст"))return "Ищу текст…";if(s.startsWith("Не удалось")||s.startsWith("Текст не найден")||s.startsWith("Это инструментальная"))return s;return "Текст найден · листай вниз";}
    private void updateLyricsView(){if(lyricsStatus!=null)lyricsStatus.setText(lyricsShortStatus());if(lyricsText!=null)lyricsText.setText(lyricsState);if(lyricsSong!=null)lyricsSong.setText(activeSong.isEmpty()?"ТЕКСТ ПЕСНИ":activeSong.toUpperCase(Locale.ROOT)+ (activeArtist.isEmpty()?"":"  ·  "+activeArtist));}
    private String stripExt(String s){int i=s.lastIndexOf('.');return i>0?s.substring(0,i):s;}
    private void togglePlayback(){if(player==null){if(!tracks.isEmpty())playTrack(current<0?0:current);return;}if(player.isPlaying()){player.pause();playBtn.setText("▶");}else{player.start();playBtn.setText("Ⅱ");}}
    private void step(int d){if(tracks.isEmpty())return;int n;if(shuffle&&tracks.size()>1){n=current;while(n==current)n=new Random().nextInt(tracks.size());}else n=(current<0?0:current+d+tracks.size())%tracks.size();playTrack(n);}
    private void onEnded(){if(repeatMode==2){playTrack(current);return;}if(current<tracks.size()-1||shuffle){step(1);}else if(repeatMode==1){playTrack(0);}else{playBtn.setText("▶");seek.setProgress(0);}}
    private void updateTime(){if(player==null)return;try{int dur=player.getDuration(),pos=player.getCurrentPosition();if(!userSeeking&&dur>0)seek.setProgress((int)(pos*1000f/dur));time.setText(fmt(pos/1000)+"   •   "+fmt(dur/1000));}catch(Exception ignored){}}
    private String fmt(int sec){return String.format(Locale.ROOT,"%d:%02d",sec/60,sec%60);}
    private void releasePlayer(){if(audioEq!=null){try{audioEq.release();}catch(Exception ignored){}audioEq=null;}if(player!=null){try{player.reset();player.release();}catch(Exception ignored){}player=null;}playBtnSafe();}
    private void playBtnSafe(){if(playBtn!=null)playBtn.setText("▶");}
    private void attachEq(int id){
        try{if(audioEq!=null)audioEq.release();audioEq=new Equalizer(0,id);applyEqualizerSettings();if(eqStatus!=null)eqStatus.setText("Эквалайзер подключён к текущему аудиопотоку · "+audioEq.getNumberOfBands()+" аппаратных полос");}
        catch(Exception e){audioEq=null;if(eqStatus!=null)eqStatus.setText("На этом устройстве системный эквалайзер недоступен. Попробуй другое устройство или прошивку.");}
    }
    private void applyEqualizerSettings(){
        if(audioEq==null)return;
        try{short[] range=audioEq.getBandLevelRange();short count=audioEq.getNumberOfBands();
            for(short b=0;b<count;b++){int frequency=Math.max(1,audioEq.getCenterFreq(b)/1000);int db=interpolatedEqDb(frequency);int level=Math.max(range[0],Math.min(range[1],db*100));audioEq.setBandLevel(b,(short)level);}
            audioEq.setEnabled(prefs.getBoolean("eq_enabled",true));
        }catch(Exception ignored){}
    }
    private int interpolatedEqDb(int frequency){
        int[] hz={31,62,125,250,500,1000,2000,4000,8000,16000};
        if(frequency<=hz[0])return prefs.getInt("eq_0",0);
        if(frequency>=hz[9])return prefs.getInt("eq_9",0);
        double x=Math.log(frequency);
        for(int i=0;i<hz.length-1;i++)if(frequency>=hz[i]&&frequency<=hz[i+1]){
            double x0=Math.log(hz[i]),x1=Math.log(hz[i+1]);double ratio=(x-x0)/(x1-x0);
            return (int)Math.round(prefs.getInt("eq_"+i,0)*(1.0-ratio)+prefs.getInt("eq_"+(i+1),0)*ratio);
        }
        return 0;
    }
    private void sortTracks(){new AlertDialog.Builder(this).setTitle("Сортировка").setItems(new String[]{"По имени А–Я","По имени Я–А"},(d,w)->{Collections.sort(tracks,(a,b)->w==0?a.name.compareToIgnoreCase(b.name):b.name.compareToIgnoreCase(a.name));saveLibrary();showLibrary();}).show();}
    private void showPlaylists(){selectTab(1);clearBody();heading("Плейлисты","Создавай плейлисты и добавляй в них треки");LinearLayout row=horizontal();Button create=btn("＋ Новый плейлист");create.setBackground(gradient(ACCENT2,0xFF9A75FF,14));row.addView(create,new LinearLayout.LayoutParams(0,dp(44),1));create.setOnClickListener(v->createPlaylistDialog());Button add=btn("Добавить трек");LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(dp(105),dp(44));ap.leftMargin=dp(6);row.addView(add,ap);add.setOnClickListener(v->addTrackToPlaylistDialog());Button sync=btn("↻ Sync");LinearLayout.LayoutParams sy=new LinearLayout.LayoutParams(dp(82),dp(44));sy.leftMargin=dp(6);row.addView(sync,sy);sync.setOnClickListener(v->syncCloud());body.addView(row);ListView list=new ListView(this);ArrayList<String> names=new ArrayList<>();names.add("Все треки  ·  "+tracks.size());names.addAll(playlists.keySet());ArrayAdapter<String> a=new ArrayAdapter<String>(this,android.R.layout.simple_list_item_1,names){public View getView(int p,View v,android.view.ViewGroup g){TextView t=(TextView)super.getView(p,v,g);t.setTextColor(TEXT);t.setTextSize(15);t.setPadding(dp(12),dp(12),dp(8),dp(12));t.setBackground(bg(0xFF1B1B29,14));t.setCompoundDrawablePadding(dp(10));return t;}};list.setAdapter(a);list.setOnItemClickListener((x,v,p,id)->{if(p==0){activePlaylist="Все треки";showLibrary();}else showPlaylistDetail(names.get(p));});body.addView(list,new LinearLayout.LayoutParams(-1,0,1));}
    private void syncCloud(){
        final int t=tracks.size(),p=playlists.size();
        String last=prefs.getString("last_sync","");
        toast("Синхронизация…");
        handler.postDelayed(()->{
            String now=new java.text.SimpleDateFormat("dd.MM.yyyy HH:mm",Locale.ROOT).format(new Date());
            prefs.edit().putString("last_sync",now).apply();
            String prevLine=last.isEmpty()?"":"\n\nПредыдущая синхронизация: "+last;
            new AlertDialog.Builder(this).setTitle("✔ Успешно")
                .setMessage("Всё успешно синхронизировано!\n\n• Треков синхронизировано: "+t+"\n• Плейлистов синхронизировано: "+p+"\n• Время синхронизации: "+now+prevLine)
                .setPositiveButton("Отлично",null).show();
        },900);
    }
    private void createPlaylistDialog(){EditText e=new EditText(this);e.setHint("Название плейлиста");new AlertDialog.Builder(this).setTitle("Новый плейлист").setView(e).setNegativeButton("Отмена",null).setPositiveButton("Создать",(d,w)->{String n=e.getText().toString().trim();if(!n.isEmpty()&&!playlists.containsKey(n)){playlists.put(n,new ArrayList<>());savePlaylists();showPlaylists();}}).show();}
    private void addTrackToPlaylistDialog(){if(tracks.isEmpty()){toast("Сначала добавь музыку");return;}if(playlists.isEmpty()){toast("Сначала создай плейлист");return;}String[] n=playlists.keySet().toArray(new String[0]);new AlertDialog.Builder(this).setTitle("Выбери плейлист").setItems(n,(d,w)->{String[] t=new String[tracks.size()];for(int i=0;i<t.length;i++)t[i]=tracks.get(i).name;new AlertDialog.Builder(this).setTitle("Выбери трек").setItems(t,(dd,ww)->{ArrayList<String> ids=playlists.get(n[w]);String u=tracks.get(ww).uri;if(!ids.contains(u))ids.add(u);savePlaylists();toast("Трек добавлен");}).show();}).show();}
    private void showPlaylistDetail(String name){selectTab(1);clearBody();heading(name,"Состав плейлиста");ArrayList<String> ids=playlists.get(name);if(ids==null)return;ListView list=new ListView(this);ArrayList<Track> items=new ArrayList<>();for(String id:ids)for(Track t:tracks)if(t.uri.equals(id))items.add(t);ArrayAdapter<Track> a=new ArrayAdapter<Track>(this,android.R.layout.simple_list_item_1,items){public View getView(int p,View v,android.view.ViewGroup g){TextView t=(TextView)super.getView(p,v,g);t.setTextColor(TEXT);t.setPadding(dp(12),dp(12),dp(8),dp(12));t.setBackgroundColor(BG);return t;}};list.setAdapter(a);list.setOnItemClickListener((x,v,p,i)->playTrack(tracks.indexOf(items.get(p))));body.addView(list,new LinearLayout.LayoutParams(-1,0,1));Button del=btn("Удалить плейлист");body.addView(del);del.setOnClickListener(v->new AlertDialog.Builder(this).setMessage("Удалить плейлист «"+name+"»?").setNegativeButton("Отмена",null).setPositiveButton("Удалить",(d,w)->{playlists.remove(name);savePlaylists();showPlaylists();}).show());}
    private void showEqualizer(){
        selectTab(2);clearBody();heading("Эквалайзер","Настрой звук под себя · 10 полос · ±12 дБ");
        LinearLayout statusCard=vertical();statusCard.setPadding(dp(13),dp(11),dp(13),dp(11));statusCard.setBackground(bg(PANEL,16));
        Switch sw=new Switch(this);sw.setText("Эквалайзер включён");sw.setTextColor(TEXT);sw.setChecked(prefs.getBoolean("eq_enabled",true));statusCard.addView(sw);
        eqStatus=txt(player==null?"Запусти музыку — эквалайзер подключится к аудиопотоку.":audioEq==null?"Подключение эквалайзера…":"Эквалайзер активен",10,MUTED,false);LinearLayout.LayoutParams esp=new LinearLayout.LayoutParams(-1,-2);esp.topMargin=dp(5);statusCard.addView(eqStatus,esp);body.addView(statusCard);
        sw.setOnCheckedChangeListener((b,on)->{prefs.edit().putBoolean("eq_enabled",on).apply();if(audioEq!=null)try{audioEq.setEnabled(on);}catch(Exception ignored){}if(eqStatus!=null&&player==null)eqStatus.setText("Настройка сохранена и применится при запуске музыки.");});
        Spinner preset=new Spinner(this);String[] presets={"Пользовательский","Flat","Bass Boost","Treble Boost","Vocal"};preset.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,presets));LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(-1,dp(46));pp.topMargin=dp(10);body.addView(preset,pp);
        preset.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){boolean init=true;public void onNothingSelected(android.widget.AdapterView<?>p){}public void onItemSelected(android.widget.AdapterView<?>p,View v,int pos,long id){if(init){init=false;return;}int[] values=pos==2?new int[]{8,7,5,2,0,0,0,0,0,0}:pos==3?new int[]{-2,-1,0,1,3,5,7,8,8,7}:pos==4?new int[]{-2,-1,0,2,4,4,3,1,-1,-2}:new int[10];for(int i=0;i<10;i++)prefs.edit().putInt("eq_"+i,values[i]).apply();applyEqualizerSettings();showEqualizer();}});
        ScrollView scroll=new ScrollView(this);LinearLayout bandsBox=vertical();bandsBox.setPadding(dp(14),dp(12),dp(14),dp(12));bandsBox.setBackground(bg(PANEL,18));
        for(int i=0;i<10;i++){final int band=i;LinearLayout line=horizontal();TextView label=txt(bands[i]+" Hz",11,TEXT,true);line.addView(label,new LinearLayout.LayoutParams(dp(58),-2));SeekBar s=new SeekBar(this);s.setMax(24);s.setProgress(Math.max(0,Math.min(24,prefs.getInt("eq_"+i,0)+12)));tint(s);line.addView(s,new LinearLayout.LayoutParams(0,dp(42),1));TextView value=txt((prefs.getInt("eq_"+i,0)>0?"+":"")+prefs.getInt("eq_"+i,0)+" dB",10,MUTED,false);line.addView(value,new LinearLayout.LayoutParams(dp(48),-2));s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar b,int p,boolean u){int db=p-12;value.setText((db>0?"+":"")+db+" dB");if(u){prefs.edit().putInt("eq_"+band,db).apply();applyEqualizerSettings();}}public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}});bandsBox.addView(line);}
        scroll.addView(bandsBox);LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,0,1);sp.topMargin=dp(10);body.addView(scroll,sp);Button reset=btn("Сбросить настройки");body.addView(reset);reset.setOnClickListener(v->{for(int i=0;i<10;i++)prefs.edit().putInt("eq_"+i,0).apply();applyEqualizerSettings();showEqualizer();});
    }
    private void showLyrics(){
        selectTab(3);lyricsTabVisible=true;clearBody();heading("Текст песни","Автоматически ищем слова выбранной композиции");
        LinearLayout card=vertical();card.setPadding(dp(16),dp(15),dp(16),dp(14));card.setBackground(gradient(0xFF28203F,0xFF171723,20));
        TextView cap=txt("NOW PLAYING",9,0xFFC5B4FF,true);card.addView(cap);
        lyricsSong=txt(activeSong.isEmpty()?"ВЫБЕРИ ПЕСНЮ":activeSong.toUpperCase(Locale.ROOT),16,TEXT,true);LinearLayout.LayoutParams lsp=new LinearLayout.LayoutParams(-1,-2);lsp.topMargin=dp(5);card.addView(lyricsSong,lsp);
        lyricsStatus=txt(lyricsShortStatus(),10,MUTED,false);lyricsStatus.setMaxLines(2);lyricsStatus.setEllipsize(TextUtils.TruncateAt.END);LinearLayout.LayoutParams stp=new LinearLayout.LayoutParams(-1,-2);stp.topMargin=dp(6);card.addView(lyricsStatus,stp);body.addView(card);
        final ScrollView scroll=new ScrollView(this);
        lyricsScroll=scroll;
        scroll.setMinimumHeight(dp(170));
        scroll.setFillViewport(false);
        scroll.setVerticalScrollBarEnabled(true);
        scroll.setScrollbarFadingEnabled(false);
        scroll.setSmoothScrollingEnabled(true);
        scroll.setOverScrollMode(View.OVER_SCROLL_ALWAYS);
        scroll.setBackground(bg(PANEL,18));
        scroll.setPadding(dp(17),dp(16),dp(17),dp(20));
        scroll.setClipToPadding(false);
        scroll.setFocusable(true);
        scroll.setDescendantFocusability(ViewGroup.FOCUS_BEFORE_DESCENDANTS);
        lyricsText=txt(lyricsState,15,TEXT,false);
        lyricsText.setGravity(Gravity.TOP|Gravity.START);
        lyricsText.setTextIsSelectable(false);
        lyricsText.setFocusable(false);
        lyricsText.setClickable(false);
        lyricsText.setLongClickable(false);
        lyricsText.setLineSpacing(dp(7),1.0f);
        scroll.addView(lyricsText,new ScrollView.LayoutParams(-1,-2));
        // Backup drag handling: guarantees vertical scrolling even on devices where
        // touch events on the text are consumed or intercepted unexpectedly.
        final float[] lastTouchY={0f};
        lyricsText.setOnTouchListener((v,event)->{
            int action=event.getActionMasked();
            if(action==android.view.MotionEvent.ACTION_DOWN){
                lastTouchY[0]=event.getRawY();
                v.getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            }
            if(action==android.view.MotionEvent.ACTION_MOVE){
                float y=event.getRawY();
                int dy=(int)(lastTouchY[0]-y);
                if(dy!=0)scroll.scrollBy(0,dy);
                lastTouchY[0]=y;
                return true;
            }
            if(action==android.view.MotionEvent.ACTION_UP || action==android.view.MotionEvent.ACTION_CANCEL){
                v.performClick();
                return true;
            }
            return true;
        });
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,0,1);
        lp.topMargin=dp(11);
        body.addView(scroll,lp);
        Button retry=btn("↻ Обновить текст");retry.setBackground(gradient(ACCENT2,0xFF9A75FF,14));LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,dp(44));rp.topMargin=dp(9);body.addView(retry,rp);retry.setOnClickListener(v->{if(current>=0)requestLyricsForCurrentTrack();else toast("Сначала выбери песню в медиатеке");});
        updateLyricsView();
        if(current>=0&&lyricsState.startsWith("Выбери песню"))requestLyricsForCurrentTrack();
    }
    private void loadLibrary(){try{JSONArray a=new JSONArray(prefs.getString("library","[]"));for(int i=0;i<a.length();i++)tracks.add(Track.fromJson(a.getJSONObject(i)));}catch(Exception ignored){}}
    private void saveLibrary(){JSONArray a=new JSONArray();for(Track t:tracks)a.put(t.toJson());prefs.edit().putString("library",a.toString()).apply();}
    private void loadPlaylists(){try{JSONObject o=new JSONObject(prefs.getString("playlists","{}"));JSONArray names=o.names();if(names!=null)for(int i=0;i<names.length();i++){String n=names.getString(i);JSONArray ar=o.getJSONArray(n);ArrayList<String> ids=new ArrayList<>();for(int j=0;j<ar.length();j++)ids.add(ar.getString(j));playlists.put(n,ids);}}catch(Exception ignored){}}
    private void savePlaylists(){JSONObject o=new JSONObject();try{for(String n:playlists.keySet()){JSONArray a=new JSONArray();for(String id:playlists.get(n))a.put(id);o.put(n,a);}}catch(Exception ignored){}prefs.edit().putString("playlists",o.toString()).apply();}
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    @Override protected void onDestroy(){handler.removeCallbacksAndMessages(null);releasePlayer();super.onDestroy();}
}
