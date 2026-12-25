package cn.qsd.probe;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.media.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import static cn.qsd.probe.Cards.*;
import static cn.qsd.probe.Ui.*;

/** A private draft. The alert services only see saved cards. */
public final class FamilyEditor extends Activity {
    private static final int PICK=31,MIC=32;
    private SharedPreferences prefs;
    private Family draft;
    private EditText real,label,phones,wx;
    private CheckBox phone,voice,video;
    private LinearLayout body,advanced;
    private Button record,listen,discard,removePhoto,save;
    private ImageView portrait;
    private LinearLayout controls;
    private TextView duration;
    private Wave wave;
    private int length;
    private String measured="";
    private static final class Wave extends View {
        final Paint paint=new Paint(1);
        float position;
        final float[] bars=new float[32];
        Wave(Context c){super(c);paint.setStrokeCap(Paint.Cap.ROUND);}
        void add(float sample){
            System.arraycopy(bars,1,bars,0,bars.length-1);
            bars[bars.length-1]=sample;invalidate();
        }
        @Override protected void onDraw(Canvas canvas){
            float step=getWidth()/34f,mid=getHeight()/2f;paint.setStrokeWidth(step*.5f);
            for(int i=0;i<bars.length;i++){
                float h=mid*(.09f+.8f*bars[i]);
                paint.setColor(position==0||i<position*32?ORANGE:0xffefc49e);
                canvas.drawLine(step*(i+1.5f),mid-h,step*(i+1.5f),mid+h,paint);
            }
        }
    }
    private String time(int ms){return String.format(Locale.ROOT,"00:%02d",(ms+500)/1000);}
    private final Runnable progress=new Runnable(){
        public void run(){
            if(player==null)return;
            try{
                int ms=player.getCurrentPosition();
                duration.setText(time(ms));wave.position=(float)ms/Math.max(1,length);
                wave.invalidate();handler.postDelayed(this,80);
            }catch(IllegalStateException ignored){stopPlayer();}
        }
    };
    private void measure(File file){
        measured=draft.clip;
        String name=measured;
        new Thread(()->{
            MediaExtractor reader=new MediaExtractor();
            float[] samples=new float[32];int ms=0;
            try{
                reader.setDataSource(file.getAbsolutePath());
                MediaFormat format=reader.getTrackFormat(0);
                ms=(int)(format.getLong(MediaFormat.KEY_DURATION)/1000);
                int initialDuration=ms;
                runOnUiThread(()->{
                    if(!isDestroyed()&&draft.clip.equals(name)&&recorder==null&&player==null){
                        length=initialDuration;duration.setText(time(length));
                    }
                });
                reader.selectTrack(0);
                // Use decoded PCM peaks, so quiet clips stay quiet in the display.
                MediaCodec decoder=MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME));
                try{
                    decoder.configure(format,null,null,0);decoder.start();
                    MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
                    boolean ended=false;
                    long until=SystemClock.elapsedRealtime()+4000;
                    while(SystemClock.elapsedRealtime()<until&&!isDestroyed()){
                        int in=ended?-1:decoder.dequeueInputBuffer(3000);
                        if(in>=0){
                            int size=reader.readSampleData(decoder.getInputBuffer(in),0);
                            ended=size<0;
                            decoder.queueInputBuffer(in,0,Math.max(0,size),ended?0:reader.getSampleTime(),ended?MediaCodec.BUFFER_FLAG_END_OF_STREAM:0);
                            if(!ended)reader.advance();
                        }
                        int out=decoder.dequeueOutputBuffer(info,3000);
                        if(out>=0){
                            java.nio.ByteBuffer pcm=decoder.getOutputBuffer(out).order(java.nio.ByteOrder.LITTLE_ENDIAN);
                            int i=(int)Math.min(31,Math.max(0,info.presentationTimeUs*32/Math.max(1,ms*1000L)));
                            int peak=0;
                            while(pcm.remaining()>=2)peak=Math.max(peak,Math.abs((int)pcm.getShort()));
                            samples[i]=Math.max(samples[i],(float)Math.sqrt(peak/32768f));
                            decoder.releaseOutputBuffer(out,false);
                            if((info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0)break;
                        }
                    }
                }finally{decoder.release();}
            }catch(Exception ignored){}finally{reader.release();}
            int total=ms;
            runOnUiThread(()->{
                if(!isDestroyed()&&draft.clip.equals(name)&&recorder==null){
                    if(player==null){length=total;duration.setText(time(total));}
                    System.arraycopy(samples,0,wave.bars,0,32);wave.invalidate();
                }
            });
        },"clip-preview").start();
    }
    private MediaRecorder recorder;
    private MediaPlayer player;
    private File pending;
    private long began;
    private boolean loading;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private void tip(String text){Toast.makeText(this,text,Toast.LENGTH_LONG).show();}
    private void title(String s){space(body,text(this,s,19,INK,true),18);}
    private void hint(String s){body.addView(text(this,s,15,MUTED,false));}
    private EditText field(String heading,String value,int id){
        LinearLayout row=stack(this,true);row.setBackground(panel(this,PAPER,18));pad(row,13,0);
        String key=id==2103?"phone":id==2104?"wx":"user";
        square(row,icon(this,key,id==2103||id==2104?GREEN:ORANGE),21);
        row.addView(text(this,"  "+heading,17,INK,true),dp(this,100),-2);space(body,row,6);
        EditText e=new EditText(this);
        e.setId(id);e.setText(value);e.setSingleLine(true);e.setTextSize(18);e.setTextColor(INK);
        e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        e.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        int pad=dp(this,13);e.setPadding(pad,pad,pad,pad);e.setBackground(null);
        e.setHintTextColor(0xff6a7c82);e.setMinHeight(dp(this,52));flex(row,e);return e;
    }
    private CheckBox toggle(String text,int id,boolean checked){
        CheckBox b=new CheckBox(this);b.setId(id);b.setText(text);b.setTextSize(17);b.setTextColor(INK);
        b.setChecked(checked);b.setMinHeight(dp(this,48));body.addView(b);return b;
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        prefs=getSharedPreferences("test",0);
        String id=getIntent().getStringExtra("id");
        boolean added=id==null||id.isEmpty();
        draft=added?new Family():Family.find(Family.load(prefs),id);
        if(draft==null){finish();return;}
        if(state!=null){draft.photo=state.getString("photo","");draft.clip=state.getString("clip","");}
        ScrollView scroll=new ScrollView(this);scroll.setId(2100);
        body=stack(this,false);pad(body,14,8);body.setFocusableInTouchMode(true);body.requestFocus();
        scroll.addView(body);install(this,scroll);
        LinearLayout bar=stack(this,true);
        TextView back=center(this,"‹",34,INK);back.setContentDescription("返回");back.setOnClickListener(v->finish());square(bar,back,48);
        flex(bar,center(this,added?"添加家人":"编辑家人",25,INK));
        TextView more=center(this,"•••",18,INK);more.setContentDescription("更多选项");square(bar,more,48);body.addView(bar);
        FrameLayout photo=new FrameLayout(this);
        portrait=new ImageView(this);portrait.setContentDescription("选择照片");portrait.setBackground(bg(this,MINT,100));
        portrait.setClipToOutline(true);portrait.setOnClickListener(v->choose());
        place(photo,portrait,154,154,Gravity.CENTER_HORIZONTAL,0,5);
        ImageView camera=icon(this,"camera",Color.WHITE);camera.setBackground(bg(this,ORANGE,24));pad(camera,10,10);
        camera.setOnClickListener(v->choose());camera.setContentDescription("更换照片");
        place(photo,camera,44,44,Gravity.CENTER_HORIZONTAL,0,111);camera.setTranslationX(dp(this,58));
        body.addView(photo);
        label=field("称呼",draft.alias,2101);label.setHint("例如 孙子");
        phones=field("电话号码",draft.phones,2103);phones.setHint("多个用逗号分隔");
        wx=field("微信备注",draft.wx,2104);wx.setHint("与来电显示一致");
        TextView expand=center(this,"姓名与提醒方式  ﹀",15,MUTED);expand.setMinHeight(dp(this,44));body.addView(expand);
        LinearLayout main=body;
        LinearLayout extra=advanced=stack(this,false);body.addView(extra);body=extra;
        extra.setVisibility(state!=null&&state.getBoolean("extra")?View.VISIBLE:View.GONE);
        if(extra.getVisibility()==View.VISIBLE)expand.setText("收起选项  ︿");
        View.OnClickListener show=v->{
            boolean open=extra.getVisibility()==View.GONE;
            extra.setVisibility(open?View.VISIBLE:View.GONE);expand.setText(open?"收起选项  ︿":"姓名与提醒方式  ﹀");
        };
        expand.setOnClickListener(show);more.setOnClickListener(show);
        real=field("姓名",draft.name,2102);real.setHint("仅在手机显示");
        hint("电话、微信至少填写一项。座机请带区号。可单独选择需要提醒的来电类型。");
        phone=toggle("普通电话",2105,added||draft.phones.isEmpty()||(draft.modes&4)!=0);
        voice=toggle("微信语音",2106,added||draft.wx.isEmpty()||(draft.modes&1)!=0);
        video=toggle("微信视频",2107,added||draft.wx.isEmpty()||(draft.modes&2)!=0);
        removePhoto=action(this,"移除照片",false,v->{draft.photo="";update();});
        discard=action(this,"移除录音",false,v->{stopPlayer();draft.clip="";update();});
        space(body,removePhoto,6);space(body,discard,6);
        body=main;
        android.text.TextWatcher availability=new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){}
            public void afterTextChanged(android.text.Editable s){updateModes();}
        };
        phones.addTextChangedListener(availability);wx.addTextChangedListener(availability);updateModes();
        FrameLayout sound=new FrameLayout(this);
        LinearLayout title=stack(this,true);square(title,icon(this,"mic",ORANGE),24);title.addView(text(this," 专属录音",20,INK,true));
        place(sound,title,-2,-2,Gravity.LEFT,10,32);
        place(sound,sticker(this,1),137,86,Gravity.RIGHT,1,0);space(body,sound,-6);
        controls=stack(this,true);controls.setBackground(panel(this,0xffffedd5,29));pad(controls,7,6);
        listen=action(this,"▶",true,v->play());pad(listen,0,0);listen.setContentDescription("试听");square(controls,listen,44);
        wave=new Wave(this);controls.addView(wave,new LinearLayout.LayoutParams(0,dp(this,38),1));
        duration=center(this,"--:--",16,INK);pad(duration,8,0);controls.addView(duration);body.addView(controls);
        record=action(this,"开始录音",false,v->{if(recorder!=null)finishRecording(true);else requestMic();});
        LinearLayout rec=stack(this,true);rec.setGravity(Gravity.CENTER);rec.addView(record,dp(this,226),-2);space(body,rec,8);
        save=action(this,"✓  保存",true,v->save(added));save.setTextSize(22);save.setMinHeight(dp(this,58));space(body,save,15);
        space(body,text(this,"录音最长 30 秒。来电或测试时，照片和录音会通过局域网明文传给已配对电视，请先征得家人同意。关闭电视语音播报后不会发送录音。",13,MUTED,false),8);
        body=extra;
        space(body,action(this,"放弃修改",false,v->finish()),8);
        if(!added){
            Button del=action(this,"删除联系人",false,v->new AlertDialog.Builder(this)
                .setTitle("删除「"+draft.alias+"」？").setMessage("这张卡、照片和录音都会从本机移除。")
                .setNegativeButton("取消",null).setPositiveButton("删除",(d,w)->{
                    List<Family> all=Family.load(prefs);all.remove(Family.find(all,draft.id));
                    commit(all);
                }).show());
            del.setTextColor(0xffa13527);del.setBackground(bg(this,0xffffece7,13));space(body,del,16);
        }
        body=main;update();
    }
    private void updateModes(){
        phone.setEnabled(!phones.getText().toString().trim().isEmpty());
        boolean useWx=!wx.getText().toString().trim().isEmpty();
        voice.setEnabled(useWx);video.setEnabled(useWx);
    }
    private void save(boolean added){
        if(loading||recorder!=null)return;
        try{
            int remembered=draft.resumeModes;
            draft.edit(real.getText().toString(),label.getText().toString(),phones.getText().toString(),
                    wx.getText().toString(),(phone.isChecked()?4:0)|(voice.isChecked()?1:0)|(video.isChecked()?2:0));
            if(draft.modes==0)draft.resumeModes=remembered;
            List<Family> all=Family.load(prefs);
            if(added)all.add(draft);else all.set(all.indexOf(Family.find(all,draft.id)),draft);
            commit(all);
        }catch(IllegalArgumentException e){tip(e.getMessage());}
    }
    private void commit(List<Family> all){
        Family.save(prefs,all);PhoneMonitor.refresh();
        tip("名单已更新");finish();
    }
    private void update(){
        Bitmap bm=FamilyMedia.thumbnail(this,draft.photo,1);
        if(bm==null)portrait.setImageResource(android.R.drawable.ic_menu_camera);else portrait.setImageBitmap(bm);
        removePhoto.setVisibility(bm==null?View.GONE:View.VISIBLE);
        boolean has=FamilyMedia.file(this,draft.clip)!=null;
        controls.setVisibility(has||recorder!=null?View.VISIBLE:View.GONE);
        if(has&&recorder==null&&!draft.clip.equals(measured))measure(FamilyMedia.file(this,draft.clip));
        listen.setVisibility(recorder==null?View.VISIBLE:View.GONE);discard.setVisibility(has?View.VISIBLE:View.GONE);
        listen.setEnabled(recorder==null);discard.setEnabled(recorder==null);
        save.setEnabled(recorder==null&&!loading);
        if(recorder==null)record.setText(has?"重新录音":"开始录音");
    }
    private void choose(){
        if(loading||recorder!=null){tip("请先完成当前操作");return;}
        stopPlayer();
        try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*")
            .addCategory(Intent.CATEGORY_OPENABLE),PICK);}
        catch(ActivityNotFoundException e){tip("未找到照片选择器");}
    }
    @Override protected void onActivityResult(int request,int code,Intent data){
        super.onActivityResult(request,code,data);
        if(request!=PICK||code!=RESULT_OK||data==null||data.getData()==null)return;
        loading=true;update();
        new Thread(()->{
            String result;
            try{result=FamilyMedia.photo(this,data.getData());}
            catch(Exception|OutOfMemoryError e){result="";}
            String path=result;
            runOnUiThread(()->{
                if(isFinishing()||isDestroyed()){File orphan=FamilyMedia.file(this,path);if(orphan!=null)orphan.delete();return;}
                loading=false;
                if(path.isEmpty())tip("照片读取失败，请换一张照片");else draft.photo=path;
                update();
            });
        },"qsd-photo").start();
    }
    @Override protected void onSaveInstanceState(Bundle out){
        if(advanced!=null)out.putBoolean("extra",advanced.getVisibility()==View.VISIBLE);out.putString("photo",draft.photo);out.putString("clip",draft.clip);super.onSaveInstanceState(out);
    }
    private void requestMic(){
        stopPlayer();
        if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},MIC);
        else startRecording();
    }
    @Override public void onRequestPermissionsResult(int request,String[] names,int[] grants){
        super.onRequestPermissionsResult(request,names,grants);
        if(request==MIC){
            if(grants.length>0&&grants[0]==0&&!isFinishing())startRecording();
            else tip("未开启麦克风，仍可用系统播报");
        }
    }
    private final Runnable timer=new Runnable(){
        public void run(){
            if(recorder==null)return;
            long elapsed=SystemClock.elapsedRealtime()-began;
            if(elapsed>=FamilyMedia.CLIP_SECONDS*1000L){finishRecording(true);return;}
            try{wave.add((float)Math.sqrt(recorder.getMaxAmplitude()/32768f));}catch(RuntimeException ignored){}
            duration.setText(time((int)elapsed));
            record.setText("停止录音　"+(elapsed/1000)+" / "+FamilyMedia.CLIP_SECONDS+" 秒");
            handler.postDelayed(this,Math.min(100L,FamilyMedia.CLIP_SECONDS*1000L-elapsed));
        }
    };
    @SuppressWarnings("deprecation") private void startRecording(){
        if(recorder!=null)return;
        pending=FamilyMedia.fresh(this,".m4a");
        try{
            recorder=new MediaRecorder();
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            recorder.setAudioChannels(1);recorder.setAudioSamplingRate(44100);recorder.setAudioEncodingBitRate(64000);
            recorder.setMaxDuration(FamilyMedia.CLIP_SECONDS*1000);
            recorder.setOutputFile(pending.getPath());
            recorder.setOnInfoListener((r,what,extra)->{
                if(r==recorder&&what==MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED)
                    finishRecording(true);
            });
            recorder.setOnErrorListener((r,what,extra)->{if(recorder==r){finishRecording(false);tip("录音中断，请重试");}});
            measured="";Arrays.fill(wave.bars,0);recorder.prepare();recorder.start();began=SystemClock.elapsedRealtime();timer.run();update();
        }catch(Exception e){finishRecording(false);tip("无法录音，请检查麦克风权限和占用情况");}
    }
    private void finishRecording(boolean keep){
        handler.removeCallbacks(timer);
        MediaRecorder r=recorder;recorder=null;
        if(r!=null){
            // The native time limit can stop the recorder just before our timer fires.
            try{r.stop();}catch(RuntimeException alreadyStopped){ /* Validate the finalized file below. */ }
            finally{r.release();}
        }
        if(keep&&pending!=null&&pending.length()>500&&pending.length()<=FamilyMedia.MAX_CLIP&&validClip(pending)){
            draft.clip=pending.getName();tip("已录好，试听满意后请保存");
        }else if(pending!=null){pending.delete();if(keep)tip("录音不可用，请重试");}
        pending=null;update();
    }
    private static boolean validClip(File file){
        MediaMetadataRetriever metadata=new MediaMetadataRetriever();
        try{
            metadata.setDataSource(file.getPath());
            long length=Long.parseLong(metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
            return length>0 && "yes".equals(metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO));
        }catch(RuntimeException invalid){return false;}
        finally{try{metadata.release();}catch(Exception ignored){}}
    }
    private void play(){
        if(player!=null){stopPlayer();return;}
        try{
            player=new MediaPlayer();player.setDataSource(FamilyMedia.file(this,draft.clip).getPath());
            player.setOnCompletionListener(p->{if(player==p)stopPlayer();});
            player.setOnErrorListener((p,w,e)->{if(player==p)stopPlayer();return true;});
            player.prepare();player.start();listen.setText("■");listen.setContentDescription("停止试听");length=player.getDuration();progress.run();
        }catch(Exception e){stopPlayer();tip("无法播放，请重新录制");}
    }
    private void stopPlayer(){if(player!=null){player.release();player=null;handler.removeCallbacks(progress);listen.setText("▶");listen.setContentDescription("试听");duration.setText(time(length));wave.position=0;wave.invalidate();}}
    @Override protected void onPause(){
        stopPlayer();if(recorder!=null)finishRecording(false);
        super.onPause();
    }
    @Override protected void onDestroy(){
        if(isFinishing()&&prefs!=null)FamilyMedia.cleanup(this,Family.load(prefs));
        super.onDestroy();
    }
}






