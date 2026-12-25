package cn.qsd.probe;
import android.app.*;
import android.content.*;
import android.os.*;
import android.provider.Settings;
import android.widget.*;
import android.view.*;
import android.graphics.*;
import java.util.*;
public class Main extends Activity {
 SharedPreferences p; LinearLayout box; TextView state,history,phoneStatus,roleSettings; LinearLayout cards;
 TextView tvState,report; EditText host,pin; Switch speech,auto; Screens ui;
 Button connect,forget; boolean busy;
 int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
 TextView label(String s,int size,int color){
  TextView t=new TextView(this); t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setPadding(0,dp(9),0,dp(7));box.addView(t);return t;
 }
 void button(String s, View.OnClickListener l){
  Cards.space(box,Cards.action(this,s,s.equals("保存并连接电视"),l),8);
 }
 public void onCreate(Bundle saved){
  super.onCreate(saved);FinderVolume.recover(this);p=getSharedPreferences("test",0);
  if(!ConnectionWatch.paired(p)&&(p.contains("pin")||p.getBoolean("run",false)))
   p.edit().remove("pin").remove("report").putBoolean("run",false).putLong("generation",System.nanoTime()).apply();
  if(!p.contains(Family.ORDER)){Family.save(p,Family.load(p));}
  if(saved==null)FamilyMedia.cleanStale(this,Family.load(p));
  ui=new Screens(this);
  box=ui.section("客厅电视");
  tvState=label("",18,Cards.GREEN);
  label("请仅在可信家庭 Wi-Fi 使用。配对码、连接密钥、称呼、照片和录音会明文传输。首次连接请填写电视地址和六位码。",15,Cards.MUTED);
  host=field("电视地址，如 192.168.1.5",p.getString("host",""));
  pin=field("电视页面上的六位配对码","");pin.setSaveEnabled(false);
  host.setId(1001);host.setSaveEnabled(false);pin.setId(1002);
  pin.setInputType(2);
  speech=ui.preference("speaker","电视语音播报","speech");
  auto=ui.preference("wx","微信提醒自动收起","audioAuto");
  ui.finderPreference();
  report=label("",16,Cards.GREEN);
  connect=Cards.action(this,"保存并连接电视",true,v->saveConnection());
  Cards.space(box,connect,8);
  forget=Cards.action(this,"解除配对",false,v->confirmForget());
  Cards.space(box,forget,8);

  box=ui.section("普通电话");
  phoneStatus=label("",15,Cards.GREEN);
  button("授权普通电话提醒",v->PhoneAccess.choose(this,false));
  label("仅普通电话需要授权。号码请在联系人卡片里填写。",15,Cards.MUTED);
  if(PhoneAccess.supported(this)){
   TextView alt=label("授权失败或拿不到号码？改用系统来电识别",15,Cards.GREEN);
   alt.setMinHeight(dp(48));alt.setGravity(Gravity.CENTER_VERTICAL);alt.setFocusable(true);
   alt.setOnClickListener(v->PhoneAccess.choose(this,true));
   roleSettings=label("爷爷来了正担任系统来电识别应用。点此打开默认应用设置，可改回原来的应用。",14,Cards.GREEN);
   roleSettings.setFocusable(true);
   roleSettings.setOnClickListener(v->{
    try{startActivity(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS));}
    catch(Exception e){tip("请在系统设置中搜索默认应用");}
   });
  }
  box=ui.section("运行自检");
  state=label("",16,Cards.INK);
  button("测试电视提醒",v->ui.preview());
  label("仅在可信 Wi-Fi 测试。照片和录音通过局域网明文传输，专属录音会循环播放，最长 32 秒。",14,Cards.MUTED);
  button("20 秒息屏自检",v->{
   if(!TvService.online||!p.getBoolean("run",false)){tip("请先保存并启动前台同步");return;}
   Standby.test(this);refresh();tip("现在回桌面并锁屏。等 40 秒后查看同步记录。");
  });
  label("自检只向电视发送无声检测，记录实际执行时间和回执。请返回桌面锁屏，40 秒后打开应用刷新记录。",14,Cards.MUTED);
  box=ui.section("微信通知");
  label("仅微信提醒需要通知使用权。爷爷来了只匹配微信来电，不发送聊天正文。",14,Cards.MUTED);
  button("打开通知使用权设置",v->{try{startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));}catch(Exception e){tip("请搜索通知使用权");}});
  label("自动收起提醒仅查询通信音频配置，不录音。",14,Cards.MUTED);
  box=ui.section("锁屏辅助与后台");
  label("在系统「应用启动管理」中关闭爷爷来了的自动管理，允许自启动、关联启动和后台活动。在「电池优化」中找到爷爷来了，选「不允许」优化。设置后可能增加耗电。",14,Cards.MUTED);
  button("打开电池优化设置",v->{
   try{startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));}
   catch(Exception e){tip("请在系统设置中搜索电池优化");}
  });
  button("打开爷爷来了应用信息",v->{
   try{startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+getPackageName())));}
   catch(Exception e){tip("请在系统设置中搜索应用启动管理");}
  });
  button("启用微信锁屏辅助",v->consent());
  button("停用界面识别与锁屏辅助",v->{
   p.edit().putBoolean("readUi",false).putBoolean("lockHelp",false).apply();
   refresh();tip("已停止读取。可在系统无障碍设置中关闭服务。");
   if(CallReader.connected())openAccess();
  });
  box=ui.section("同步记录");
  final LinearLayout logBox=box;
  final ScrollView scroll=(ScrollView)box.getParent();
  label("诊断记录仅保存在手机上。微信提醒期间记录系统音频模式和界面特征。普通电话不记录号码或称呼。",14,Cards.MUTED);
  button("清空记录",v->{p.edit().remove("log").apply();refresh();});
  label("同步记录 · 最新在上",18,Cards.INK);
  button("刷新记录",v->refresh());
  button("复制全部记录",v->copyLog());
  button("跳到最早记录 ↓",v->{
   box.requestFocus();
   android.view.inputmethod.InputMethodManager ime=getSystemService(android.view.inputmethod.InputMethodManager.class);
   if(ime!=null)ime.hideSoftInputFromWindow(v.getWindowToken(),0);
   scroll.post(()->scroll.scrollTo(0,logBox.getHeight()));
  });
  history=label("",15,Cards.INK);
  label("— 已到当前保存记录底部 —",14,Cards.GREEN);
  button("复制全部记录",v->copyLog());
  button("回到顶部 ↑",v->scroll.scrollTo(0,0));
  box=ui.sections.get(0);
  ui.finish(saved==null?0:saved.getInt("page",0));
 }
 @Override protected void onSaveInstanceState(Bundle out){
  out.putInt("page",ui.page);super.onSaveInstanceState(out);
 }
 @Override public void onBackPressed(){
  if(ui.page==0)super.onBackPressed();else ui.go(ui.page>2?ui.previous:0);
 }
 void enable(){
  p.edit().putBoolean("run",true).apply();
  TvService.connect(this);
  if(Build.VERSION.SDK_INT>=33&&!p.getBoolean("askedNotif",false)
      &&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
   p.edit().putBoolean("askedNotif",true).apply();
   requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},12);
  }
 }
 void saveConnection(){
  if(busy)return;
  String h=host.getText().toString().trim(),k=pin.getText().toString().trim();
  boolean paired=ConnectionWatch.paired(p);
  if(!Transport.local(h)||(!paired&&!k.matches("[0-9]{6}"))){tip(paired?"请核对电视地址":"请核对电视地址和六位配对码");return;}
  if(paired&&h.equals(p.getString("host",""))){saved(h,ConnectionWatch.binding(p));return;}
  busy=true;status();report.setText(paired?"正在核对电视身份…":"首次配对中…");
  String old=ConnectionWatch.binding(p);
  ConnectionWatch.worker.execute(()->{
   try{
    String key;
    if(paired){new Transport(old).check(h);key=old;}
    else key=Transport.pair(h,k);
    Link.ui.post(()->{
     busy=false;
     if(!old.equals(ConnectionWatch.binding(p)))return;
     saved(h,key);
    });
   }catch(Exception ex){
    int code=ex instanceof Transport.ErrorCode?((Transport.ErrorCode)ex).code:0;
    String msg=code==409?"电视已配对。更换手机请先在电视端解除。":
     code==429?"尝试次数过多，请等 60 秒":
     paired?"未找到已配对的电视，已保留原地址":
     code==403?"请核对六位码，并确认电视端正在等待配对":"连接失败，请检查同一 Wi-Fi、地址和防火墙";
    Link.ui.post(()->{busy=false;report.setText(msg);status();});
   }
  });
 }
 void saved(String h,String key){
  p.edit().putString("binding",key).putString("host",h).remove("pin").remove("report")
   .putBoolean("speech",speech.isChecked()).putBoolean("audioAuto",auto.isChecked())
   .putLong("generation",System.nanoTime()).putBoolean("run",true).apply();
  pin.setText("");host.clearFocus();box.requestFocus();
  if(!p.getString(PhoneBook.KEY,"").isEmpty()&&PhoneAccess.source(this).isEmpty())tip("请授权普通电话提醒，微信提醒不受影响");
  report.setText("已保存 · 重启和断网后自动连接");
  if(!isFinishing()&&!isDestroyed())enable();
  else if(!TvService.online)TvService.connect(getApplicationContext());
  refresh();
 }
 void confirmForget(){
  new AlertDialog.Builder(this).setTitle("解除电视配对？")
   .setMessage("将停止同步并尝试通知电视。家人卡片、照片和录音会保留。")
   .setNegativeButton("取消",null).setPositiveButton("解除配对",(d,w)->{
    String key=ConnectionWatch.binding(p),h=p.getString("host","");
    if(key.isEmpty()||busy)return;
    busy=true;status();report.setText("正在解除配对…");
    ConnectionWatch.worker.execute(()->{
     boolean done;
     try{new Transport(key).resolve(h).send("/unpair",Transport.EMPTY);done=true;}
     catch(Transport.ErrorCode e){done=e.code==410;}
     catch(Exception e){done=false;}
     boolean ok=done;
     Link.ui.post(()->{
      busy=false;status();
      if(!key.equals(ConnectionWatch.binding(p)))return;
      if(ok)clearPair();
      else if(!isFinishing()&&!isDestroyed()){
       report.setText("未联系到电视，配对仍保留");
       new AlertDialog.Builder(this).setTitle("仅在手机上忘记电视？")
        .setMessage("电视暂时无法连接。仅本机解除后，还需在电视页面点「解除配对」才能重新绑定。")
        .setNegativeButton("保留配对",null).setPositiveButton("仅本机解除",(x,y)->{
         if(key.equals(ConnectionWatch.binding(p)))clearPair();
        }).show();
      }
     });
    });
   }).show();
 }
 void clearPair(){
  TvService.pause(this);
  p.edit().remove("binding").remove("host").remove("pin").apply();
  host.setText("");host.setTag(null);pin.setText("");report.setText("手机已解除配对");refresh();
 }
 void updateCards(){ui.contacts();}
 void openAccess(){
  try{startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));}
  catch(Exception e){tip("请在系统设置中搜索无障碍");}
 }
 void consent(){
  new AlertDialog.Builder(this).setTitle("允许读取微信锁屏来电界面？")
   .setMessage("开启无障碍后，系统允许读取窗口内容。同步开启且手机锁屏时，亮屏或收到微信界面事件即可在提醒前检查微信活动窗口。名单内来电提醒期间也会检查微信界面。\n\n爷爷来了在本机匹配按钮、点击和计时。可能接触其他微信文字。检测到接听或拒接操作会收起提醒，即使通话仍在连接。仅向已配对电视发送名单内提醒、选定的照片和录音及关闭事件。\n\n不截图、不代操作、不保存或传输界面原文。可随时停用。请在系统中开启「爷爷来了 0.22 · 微信锁屏辅助」。")
   .setNegativeButton("取消",null)
   .setPositiveButton("同意并打开设置",(d,w)->{p.edit().putBoolean("readUi",true).putBoolean("lockHelp",true).apply();refresh();openAccess();})
   .show();
 }
 EditText field(String hint,String value){
  EditText t=new EditText(this);t.setHint(hint);t.setTextColor(Cards.INK);t.setHintTextColor(Cards.MUTED);t.setBackground(Ui.panel(this,Ui.PAPER,14));Ui.pad(t,12,13);t.setSingleLine();t.setText(value);Cards.space(box,t,8);return t;
 }
 void tip(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
 void copyLog(){
  String data=p.getString("log","");
  if(data.isEmpty()){tip("暂无记录");return;}
  ClipboardManager clip=getSystemService(ClipboardManager.class);
  if(clip==null){tip("剪贴板不可用");return;}
  ClipData out=ClipData.newPlainText("爷爷来了诊断",data);
  if(Build.VERSION.SDK_INT>=33){
   PersistableBundle b=new PersistableBundle();
   b.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE,true);out.getDescription().setExtras(b);
  }
  clip.setPrimaryClip(out);tip("已复制保存的记录");
 }
 void status(){
  boolean paired=ConnectionWatch.paired(p);
  String tv=ConnectionWatch.label(p);
  if(!tv.contentEquals(tvState.getText())){
   tvState.setText(tv);tvState.setTextColor(tv.startsWith("电视在线")?Cards.GREEN:0xff975108);
  }
  pin.setVisibility(paired?View.GONE:View.VISIBLE);
  forget.setVisibility(paired?View.VISIBLE:View.GONE);
  ui.status(tv,paired);
  forget.setEnabled(!busy);connect.setEnabled(!busy);
  host.setEnabled(!busy);pin.setEnabled(!busy);
  if(paired&&!busy){
   String current=p.getString("host","");
   if(!current.equals(host.getTag())&&!host.hasFocus()) {
    host.setText(current);host.setTag(current);
   }
  }
  String access=!p.getBoolean("lockHelp",false)?"未启用":CallReader.connected()?"已连接":"等待系统授权";
  String guard=TvService.online?"前台同步运行中":p.getBoolean("run",false)?"请点保存并连接电视以启动前台同步":"同步暂停";
  if(!TvService.error.isEmpty()&&p.getBoolean("run",false))guard+=" · "+TvService.error;
  String phone=PhoneAccess.description(this);
  if(p.getString(PhoneBook.KEY,"").isEmpty())phone+=" · 暂无已保存号码";
  else if(PhoneMonitor.listening())phone+=" · 正在监听";
  else if(!p.getBoolean("run",false))phone+=" · 同步已暂停";
  else if(!PhoneAccess.source(this).isEmpty())phone+=" · 请保存并连接电视";
  if(!phone.contentEquals(phoneStatus.getText()))phoneStatus.setText(phone);
  String value=(Probe.online?"微信监听已连接":"微信监听未连接")+"  ·  "+guard
     +"\n音频判断"+(p.getBoolean("audioAuto",true)?"开":"关")+"  ·  锁屏辅助"+access+"  ·  API "+Build.VERSION.SDK_INT
     +"\n"+Standby.state(this)
     +(!p.getBoolean("lockHelp",false)&&p.getBoolean("readUi",false)?"\n旧设置仅用于来电后的界面识别":"");
  if(!value.contentEquals(state.getText()))state.setText(value);
 }
 void refresh(){
  status();String s=p.getString("log","");
  String value=s.isEmpty()?"等待家人来电…":s;
  if(!value.contentEquals(history.getText()))history.setText(value);
 }
 final Runnable loop=new Runnable(){public void run(){status();state.postDelayed(this,1000);}};
 @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){
  super.onRequestPermissionsResult(request,permissions,results);
  PhoneAccess.permissionResult(this,request);refresh();
 }
 @Override protected void onActivityResult(int request,int result,Intent data){
  super.onActivityResult(request,result,data);
  PhoneAccess.roleResult(this,request);refresh();
 }
 public void onResume(){
  super.onResume();
  if(roleSettings!=null)roleSettings.setVisibility(PhoneAccess.holdsRole(this)?View.VISIBLE:View.GONE);
  if(p.getBoolean("run",false)&&ConnectionWatch.paired(p)&&!TvService.online)TvService.connect(this);
  ConnectionWatch.visible(true);
  updateCards();PhoneMonitor.refresh();refresh();state.postDelayed(loop,1000);
 }
 public void onPause(){ConnectionWatch.visible(false);state.removeCallbacks(loop);super.onPause();}
}


