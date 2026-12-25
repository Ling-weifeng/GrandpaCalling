package cn.qsd.probe;

import android.app.Activity;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import static cn.qsd.probe.Cards.*;

final class Ui {
 static final int CREAM=0xfffff8ed, PAPER=0xfffffcf7, ORANGE=0xffff610c, LINE=0xfff5dfc9;
 static void install(Activity a,View root){
  Window w=a.getWindow();
  w.setStatusBarColor(CREAM); w.setNavigationBarColor(CREAM);
  w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
  root.setBackgroundColor(CREAM);
  if(android.os.Build.VERSION.SDK_INT>=35){
   w.setDecorFitsSystemWindows(false);
   root.setOnApplyWindowInsetsListener((v,i)->{
    Insets b=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
    v.setPadding(b.left,b.top,b.right,b.bottom);return WindowInsets.CONSUMED;
   });
  }
  a.setContentView(root);
 }
 static void pad(View v,int x,int y){
  int a=dp(v.getContext(),x),b=dp(v.getContext(),y);v.setPadding(a,b,a,b);
 }
 static void flex(LinearLayout l,View v){l.addView(v,new LinearLayout.LayoutParams(0,-2,1));}
 static void square(LinearLayout l,View v,int n){int s=dp(l.getContext(),n);l.addView(v,s,s);}
 static GradientDrawable panel(Context c,int color,int r){
  GradientDrawable g=bg(c,color,r);g.setStroke(dp(c,1),LINE);return g;
 }
 static int res(Context c,String s){return c.getResources().getIdentifier(s,"drawable",c.getPackageName());}
 static ImageView icon(Context c,String s,int color){
  ImageView i=new ImageView(c);i.setImageResource(res(c,s));if(color!=0)i.setColorFilter(color);return i;
 }
 static TextView center(Context c,String s,int size,int color){
  TextView v=text(c,s,size,color,true);v.setGravity(Gravity.CENTER);return v;
 }
 static Switch toggle(Context c,String title,boolean on){
  Switch s=new Switch(c){
   final Paint paint=new Paint(1);
   @Override public void onDraw(Canvas canvas){
    float x=getWidth()/2f,y=getHeight()/2f,w=dp(c,23),r=dp(c,13);
    paint.setColor(isChecked()?0xff21ac27:0xffb9b3ae);
    canvas.drawRoundRect(x-w,y-r,x+w,y+r,r,r,paint);
    paint.setColor(Color.WHITE);canvas.drawCircle(x+(isChecked()?1:-1)*(w-r),y,r-dp(c,2),paint);
   }
  };s.setContentDescription(title);s.setChecked(on);
  s.setMinHeight(dp(c,48));s.setSwitchMinWidth(dp(c,48));s.setThumbTintList(android.content.res.ColorStateList.valueOf(Color.WHITE));
  s.setTrackTintList(new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_checked},{}},new int[]{0xff26af2f,0xffb5aca4}));
  return s;
 }
 static Bitmap sheet;
 static ImageView sticker(Context c,int id){
  if(sheet==null)sheet=BitmapFactory.decodeResource(c.getResources(),res(c,"mascots"));
  int w=sheet.getWidth()/3,h=sheet.getHeight();
  ImageView v=new ImageView(c);
  v.setImageBitmap(Bitmap.createBitmap(sheet,id*w+6,h/6,w-12,h*2/3));return v;
 }
 static void place(FrameLayout f,View v,int width,int height,int gravity,int x,int y){
  Context c=f.getContext();
  FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(width<0?width:dp(c,width),height<0?height:dp(c,height),gravity);
  if((gravity&7)==Gravity.RIGHT)lp.rightMargin=dp(c,x);else lp.leftMargin=dp(c,x);
  lp.topMargin=dp(c,y);f.addView(v,lp);
 }
 static FrameLayout header(Context c,String title,int mascot){
  FrameLayout f=new FrameLayout(c);
  View landscape=new View(c){
   protected void onDraw(Canvas canvas){
    Paint p=new Paint(1);float w=getWidth(),h=getHeight();
    for(int i=0;i<8;i++){
     p.setColor(i%2==0?0xffd7eeb6:0xffc4e69a);
     canvas.drawOval((i-1)*w/6,h*(i%2==0?.55f:.68f),(i+1)*w/6,h*1.45f,p);
    }
   }
  };
  place(f,landscape,-1,100,Gravity.TOP,0,0);
  boolean family=mascot==0;
  int width=Math.min(family?148:180,Math.round(c.getResources().getConfiguration().screenWidthDp*.37f));
  place(f,sticker(c,mascot),width,105,Gravity.RIGHT,family?58:10,1);
  TextView t=text(c,title,28,INK,true);t.setMaxLines(1);t.setAutoSizeTextTypeUniformWithConfiguration(12,28,1,android.util.TypedValue.COMPLEX_UNIT_SP);t.setMaxWidth(dp(c,c.getResources().getConfiguration().screenWidthDp-width-(family?76:30)));
  place(f,t,c.getResources().getConfiguration().screenWidthDp-width-(family?76:30),64,Gravity.CENTER_VERTICAL,16,0);t.setGravity(Gravity.CENTER_VERTICAL);
  return f;
 }
 static View face(Context c,Family f,int size){
  Bitmap b=FamilyMedia.thumbnail(c,f.photo,1);
  FrameLayout rim=new FrameLayout(c);rim.setBackground(bg(c,Color.WHITE,size));pad(rim,3,3);
  View v;
  if(b==null){
   v=center(c,f.alias.isEmpty()?"家":f.alias.substring(0,f.alias.offsetByCodePoints(0,1)),size/3,0xff994015);
   v.setBackground(bg(c,0xffffdfb4,size));
  }else{
   ImageView im=new ImageView(c);im.setImageBitmap(b);im.setScaleType(ImageView.ScaleType.CENTER_CROP);
   im.setBackground(bg(c,PAPER,size));im.setClipToOutline(true);v=im;
  }
  rim.addView(v,-1,-1);rim.setContentDescription(f.alias);return rim;
 }
}





