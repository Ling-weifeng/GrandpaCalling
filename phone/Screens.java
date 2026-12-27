package cn.qsd.probe;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import static cn.qsd.probe.Cards.*;
import static cn.qsd.probe.Ui.*;

final class Screens {
 final Main a;
 final LinearLayout root,nav,home,family,settings,faces;
 final FrameLayout pages;
 final ArrayList<LinearLayout> sections=new ArrayList<>();
 final TextView[] labels=new TextView[3];
 final ImageView[] icons=new ImageView[3];
 TextView connection,device,phone,wx,lock,reminder,phoneAccess,wxAccess;
 Switch run;
 boolean rendering;
 int page,previous=2;
 Screens(Main a){
  this.a=a;
  root=stack(a,false);pages=new FrameLayout(a);
  root.addView(pages,new LinearLayout.LayoutParams(-1,0,1));
  nav=stack(a,true);nav.setBackground(panel(a,PAPER,20));pad(nav,0,7);root.addView(nav);
  String[] tabs={"首页","家人","设置"},glyphs={"home","people","gear"};
  for(int i=0;i<3;i++){
   int idx=i;
   LinearLayout item=stack(a,false);item.setGravity(Gravity.CENTER);
   square(item,icons[i]=icon(a,glyphs[i],INK),27);
   labels[i]=center(a,tabs[i],15,INK);pad(labels[i],0,1);item.addView(labels[i]);
   item.setOnClickListener(v->go(idx));flex(nav,item);
  }
  home=page();family=page();settings=page();
  LinearLayout banner=stack(a,true);pad(banner,18,16);
  square(banner,icon(a,"grandpa",0),49);
  android.text.SpannableString slogan=new android.text.SpannableString("让家人的来电看得见");
  slogan.setSpan(new android.text.style.ForegroundColorSpan(0xffb44300),6,slogan.length(),0);
  TextView headline=text(a,"",24,INK,true);
  headline.setText(slogan);headline.setPadding(a.dp(13),0,0,0);
  headline.setAutoSizeTextTypeUniformWithConfiguration(18,24,1,android.util.TypedValue.COMPLEX_UNIT_SP);
  headline.setMaxLines(2);
  flex(banner,headline);home.addView(banner);
  ImageView room=icon(a,"lounge",0);room.setAdjustViewBounds(true);room.setMaxHeight(a.dp(235));
  room.setScaleType(ImageView.ScaleType.CENTER_CROP);home.addView(room,-1,-2);
  LinearLayout area=stack(a,false);pad(area,14,0);space(home,area,-12);
  LinearLayout status=stack(a,false);status.setBackground(panel(a,PAPER,23));pad(status,10,12);area.addView(status);
  LinearLayout tv=stack(a,true);pad(tv,6,0);square(tv,icon(a,"tv",0xff744021),41);
  LinearLayout title=stack(a,false);pad(title,14,0);
  title.addView(text(a,"客厅电视",23,INK,true));
  connection=text(a,"",16,GREEN,true);pad(connection,0,0);title.addView(connection);
  flex(tv,title);tv.addView(center(a,"›",28,MUTED));tv.setOnClickListener(v->go(3));status.addView(tv);
  LinearLayout enable=stack(a,true);pad(enable,6,0);
  flex(enable,reminder=text(a,"",18,INK,true));run=toggle(a,"来电提醒",false);
  run.setOnCheckedChangeListener((v,on)->{
   if(rendering)return;
   if(!ConnectionWatch.paired(a.p)){go(3);}
   else if(run.isChecked())a.enable();else TvService.pause(a);
   a.refresh();
  });
  enable.addView(run);status.addView(enable);
  LinearLayout checks=stack(a,true);status.addView(checks);
  phone=check(checks,"phone","电话提醒",4,ORANGE);
  checks.addView(new View(a),a.dp(7),1);
  wx=check(checks,"wx","微信提醒",6,0xff25ad27);
  LinearLayout h=stack(a,true);pad(h,6,12);flex(h,text(a,"我的家人",21,INK,true));
  h.addView(text(a,"全部  ›",17,INK,true));h.setOnClickListener(v->go(1));area.addView(h);
  faces=stack(a,true);area.addView(faces);
  FrameLayout top=header(a,"我的家人",0);
  TextView add=center(a,"＋",27,Color.WHITE);pad(add,0,0);add.setBackground(bg(a,ORANGE,24));
  add.setContentDescription("添加家人");add.setOnClickListener(v->open(a,""));
  place(top,add,46,46,Gravity.RIGHT|Gravity.CENTER_VERTICAL,12,0);
  family.addView(top);a.cards=stack(a,false);pad(a.cards,11,0);family.addView(a.cards);
  settings.addView(header(a,"设置",2));
  group("设备管理");device=entry("tv","客厅电视",3,0xff288dba);
  group("提醒设置");
 }
 LinearLayout page(){
  ScrollView s=new ScrollView(a);s.setVerticalScrollBarEnabled(false);
  LinearLayout list=stack(a,false);list.setPadding(0,0,0,a.dp(20));s.addView(list);pages.addView(s,-1,-1);
  return list;
 }
 LinearLayout section(String name){
  LinearLayout l=page();sections.add(l);pad(l,18,12);
  l.setFocusableInTouchMode(true);
  TextView back=text(a,"‹  "+name,24,INK,true);back.setMinHeight(a.dp(56));back.setOnClickListener(v->go(previous));
  l.addView(back);return l;
 }
 void go(int n){
  if(n>2&&page<=2)previous=page;
  page=n;
  for(int i=0;i<pages.getChildCount();i++)pages.getChildAt(i).setVisibility(i==n?View.VISIBLE:View.GONE);
  nav.setVisibility(n>2?View.GONE:View.VISIBLE);
  for(int i=0;i<3;i++){
   int color=i==n?0xffed5005:INK;
   labels[i].setTextColor(color);icons[i].setColorFilter(color);
   ((View)labels[i].getParent()).setSelected(i==n);
  }
  if(n>=3)sections.get(n-3).requestFocus();
  if(n==8)a.refresh();
  if(n<=2)a.getSystemService(android.view.inputmethod.InputMethodManager.class).hideSoftInputFromWindow(root.getWindowToken(),0);
 }
 TextView check(LinearLayout parent,String glyph,String title,int dest,int color){
  LinearLayout area=stack(a,true);area.setGravity(Gravity.CENTER);
  area.setBackground(panel(a,CREAM,16));pad(area,a.getResources().getConfiguration().screenWidthDp>=380?14:5,8);
  square(area,icon(a,glyph,color),28);
  LinearLayout l=stack(a,false);pad(l,5,0);l.addView(center(a,title,16,INK));
  TextView t=center(a,"",14,GREEN);pad(t,0,0);l.addView(t);flex(area,l);
  area.setOnClickListener(v->go(dest));flex(parent,area);return t;
 }
 LinearLayout group;
 void group(String title){
  TextView t=text(a,title,16,INK,true);pad(t,21,6);settings.addView(t);
  group=stack(a,false);group.setBackground(panel(a,PAPER,18));
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(a.dp(13),0,a.dp(13),a.dp(4));
  settings.addView(group,lp);
 }
 LinearLayout row(String glyph,String title,int color){
  if(group.getChildCount()>0){
   View line=new View(a);line.setBackgroundColor(LINE);
   LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,1);lp.leftMargin=a.dp(51);group.addView(line,lp);
  }
  LinearLayout l=stack(a,true);pad(l,14,0);l.setMinimumHeight(a.dp(50));square(l,icon(a,glyph,color),23);
  TextView t=text(a,title,17,INK,true);pad(t,11,4);flex(l,t);group.addView(l);return l;
 }
 TextView entry(String glyph,String title,int dest,int color){
  LinearLayout l=row(glyph,title,color);TextView t=text(a,"",15,GREEN,true);l.addView(t);
  l.addView(center(a,"  ›",22,MUTED));
  l.setOnClickListener(v->{if(dest>=0)go(dest);else new AlertDialog.Builder(a).setTitle("爷爷来了  0.23")
   .setMessage("家人的来电，在客厅电视上提醒。\n\n仅限可信家庭网络。配对码、连接密钥、称呼、照片和录音会明文传输，请先征得家人同意。此测试版使用电子寻机提示音。").setPositiveButton("知道了",null).show();});return t;
 }
 Switch preference(String glyph,String label,String key){
  LinearLayout l=row(glyph,label,glyph.equals("wx")?0xff25ad27:ORANGE);
  Switch s=toggle(a,label,a.p.getBoolean(key,true));
  s.setOnCheckedChangeListener((v,on)->a.p.edit().putBoolean(key,on).apply());l.addView(s);return s;
 }
 void finderPreference(){
  LinearLayout l=row("finder","智能寻机",0xff16866b);
  Switch s=toggle(a,"智能寻机",a.p.getBoolean(SmartFinder.KEY,false));
  l.addView(s);
  l.setOnClickListener(v->s.toggle());
  s.setOnCheckedChangeListener((v,on)->{
   a.p.edit().putBoolean(SmartFinder.KEY,on).apply();
   if(!on)SmartFinder.stop();
   else a.tip("寻机时将尝试临时调高闹钟音量，结束后恢复");
  });
  TextView hint=text(a,"静音或振动时，家人来电会播放寻机提示，最长 30 秒。临时将闹钟音量调至最大，结束后恢复。连接耳机时不自动调高。",14,MUTED,false);
  hint.setPadding(a.dp(48),0,a.dp(14),a.dp(13));group.addView(hint);
 }
 void finish(int n){
  group("权限与运行");
  phoneAccess=entry("phone","普通电话",4,0xff169b73);wxAccess=entry("wx","微信通知",6,0xff26ab22);
  lock=entry("lock","锁屏辅助与后台",7,0xffef9400);
  group("更多");entry("pulse","运行自检",5,0xff21b347);entry("clock","同步记录",8,0xff338ecb);
  entry("info","关于爷爷来了",-1,INK);
  entry("heart","支持作者",pages.getChildCount(),MUTED);
  Support.setup(a,section("支持作者"));
  install(a,root);go(n);
 }
 void status(String tv,boolean paired){
  boolean online=tv.startsWith("电视在线"),running=paired&&a.p.getBoolean("run",false);
  connection.setText(online?"●  在线":!paired?"○  点击配对":tv);
  connection.setTextColor(online?GREEN:0xffa24c0e);
  device.setText(online?"已连接":paired?"已配对":"去配对");device.setTextColor(online?GREEN:MUTED);
  rendering=true;run.setChecked(running);rendering=false;run.setEnabled(!a.busy);
  reminder.setText(running?"来电提醒已开启":"来电提醒未开启");
  boolean tel=!PhoneAccess.source(a).isEmpty();
  ready(phone,phoneAccess,tel);ready(wx,wxAccess,Probe.online);
  boolean active=a.p.getBoolean("lockHelp",false)&&CallReader.connected();
  lock.setText(active?"已开启":"未启用");lock.setTextColor(active?GREEN:MUTED);
 }
 void ready(TextView home,TextView settings,boolean ok){
  home.setText(ok?"✓ 已就绪":"去设置 ›");home.setTextColor(ok?GREEN:0xffb44300);
  settings.setText(ok?"已开启":"未就绪");settings.setTextColor(ok?GREEN:MUTED);
 }
 void contacts(){
  faces.removeAllViews();Cards.show(a,a.cards);
  java.util.List<Family> all=Family.load(a.p);
  int size=Math.min(80,(a.getResources().getConfiguration().screenWidthDp-48)/4);
  for(int i=0;i<4;i++){
   LinearLayout cell=stack(a,false);cell.setGravity(Gravity.CENTER);
   if(i<3&&i<all.size()){
    Family f=all.get(i);square(cell,face(a,f,size),size);
    TextView t=center(a,f.alias,17,INK);t.setSingleLine();t.setEllipsize(android.text.TextUtils.TruncateAt.END);cell.addView(t);
    cell.setOnClickListener(v->open(a,f.id));
   }else if(i==Math.min(3,all.size())){
    TextView plus=center(a,"＋",33,ORANGE);plus.setBackground(panel(a,0xffffeed9,size));square(cell,plus,size);
    cell.addView(center(a,"添加",17,INK));cell.setOnClickListener(v->open(a,""));
   }
   flex(faces,cell);
  }
 }
 void preview(){
  java.util.List<Family> all=Family.load(a.p);if(all.isEmpty()){a.tip("请先添加家人");return;}
  String[] titles=new String[all.size()];for(int i=0;i<titles.length;i++)titles[i]=all.get(i).alias;
  new AlertDialog.Builder(a).setTitle("选择测试家人").setItems(titles,(d,i)->Cards.preview(a,all.get(i))).show();
 }
}






