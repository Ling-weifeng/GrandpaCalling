package cn.qsd.probe;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import java.util.*;
import static cn.qsd.probe.Ui.*;

final class Cards {
    static final int INK=0xff402116, GREEN=0xff198423, MUTED=0xff805f4b, MINT=0xffffeedb;
    static int dp(Context c,int n){return Math.round(n*c.getResources().getDisplayMetrics().density);}
    static GradientDrawable bg(Context c,int color,int radius){
        GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(c,radius));return g;
    }
    static LinearLayout stack(Context c,boolean horizontal){
        LinearLayout l=new LinearLayout(c);l.setOrientation(horizontal?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        if(horizontal)l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }
    static TextView text(Context c,String s,int size,int color,boolean bold){
        TextView t=new TextView(c);t.setText(s);t.setTextSize(size);t.setTextColor(color);
        if(bold)t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0,dp(c,4),0,dp(c,4));return t;
    }
    static Button action(Context c,String s,boolean primary,View.OnClickListener tap){
        Button b=new Button(c);b.setText(s);b.setTextSize(16);b.setTextColor(primary?Color.WHITE:INK);
        b.setBackground(primary?bg(c,ORANGE,30):panel(c,PAPER,26));b.setTypeface(Typeface.DEFAULT_BOLD);b.setStateListAnimator(null);b.setMinimumWidth(0);b.setMinHeight(dp(c,50));b.setMinWidth(0);
        b.setPadding(dp(c,6),dp(c,8),dp(c,6),dp(c,8));b.setOnClickListener(tap);return b;
    }
    static void rowButton(LinearLayout row,Button b){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);
        if(row.getChildCount()>0)lp.leftMargin=dp(row.getContext(),8);
        row.addView(b,lp);
    }
    static void space(LinearLayout parent,View child,int top){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(parent.getContext(),top);
        parent.addView(child,lp);
    }
    static void show(Main a,LinearLayout list){
        list.removeAllViews();
        List<Family> all=Family.load(a.p);
        if(all.isEmpty()){
            space(list,center(a,"添加家人后，电话和微信会分别显示保存状态",16,MUTED),32);
            space(list,action(a,"＋  添加家人",true,v->open(a,"")),14);
        }
        int[] colors={0xffe2f2ff,0xffffe6de,0xffe1f6e4,0xffffefcc};
        int index=0;
        for(Family f:all){
            LinearLayout card=stack(a,true);pad(card,12,13);card.setBackground(bg(a,colors[index++%4],21));
            int size=Math.min(88,a.getResources().getConfiguration().screenWidthDp/5);
            View avatar=face(a,f,size);square(card,avatar,size);avatar.setOnClickListener(v->open(a,f.id));
            LinearLayout detail=stack(a,false);pad(detail,7,0);flex(card,detail);
            detail.addView(text(a,f.alias,22,INK,true));
            saved(detail,"phone","电话",!f.phones.isEmpty());
            saved(detail,"wx","微信",!f.wx.isEmpty());
            LinearLayout audio=stack(a,true);square(audio,icon(a,"mic",INK),18);
            flex(audio,text(a,f.clip.isEmpty()?" 系统播报":" 已设置录音",14,INK,true));detail.addView(audio);
            LinearLayout actions=stack(a,false);actions.setGravity(Gravity.RIGHT);
            Switch s=toggle(a,f.alias+"的提醒",f.modes!=0);
            s.setOnCheckedChangeListener((button,on)->{
                List<Family> fresh=Family.load(a.p);
                Family item=Family.find(fresh,f.id);
                if(item!=null){
                    int available=(item.wx.isEmpty()?0:3)|(item.phones.isEmpty()?0:4);
                    if(s.isChecked()){
                        int last=item.resumeModes&available;
                        item.modes=last==0?available:last;
                    }else{item.resumeModes=item.modes;item.modes=0;}
                    try{Family.save(a.p,fresh);PhoneMonitor.refresh();}
                    catch(IllegalArgumentException e){a.tip(e.getMessage());a.updateCards();}
                }
            });
            actions.addView(s);
            if(all.stream().anyMatch(x->f.compatible(x))){
                TextView merge=center(a,"合并",15,MUTED);merge.setOnClickListener(v->merge(a,f,all));
                actions.addView(merge,dp(a,80),dp(a,44));
            }else actions.addView(new View(a),1,dp(a,31));
            LinearLayout edit=stack(a,true);edit.setGravity(Gravity.CENTER);edit.setBackground(panel(a,PAPER,22));
            square(edit,icon(a,"edit",INK),17);edit.addView(text(a," 编辑",16,INK,true));
            edit.setOnClickListener(v->open(a,f.id));actions.addView(edit,dp(a,82),dp(a,44));
            card.addView(actions);space(list,card,13);
        }
    }
    static void saved(LinearLayout detail,String icon,String title,boolean saved){
        Context c=detail.getContext();LinearLayout row=stack(c,true);
        square(row,icon(c,icon,saved?GREEN:MUTED),20);
        row.addView(text(c," "+title+"  ",16,saved?INK:MUTED,true));
        TextView t=center(c,saved?"✓":"–",13,saved?Color.WHITE:MUTED);pad(t,0,0);t.setIncludeFontPadding(false);t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP,13);
        t.setBackground(bg(c,saved?0xff1da724:0x23a17b60,10));
        t.setContentDescription(title+(saved?"已保存":"未设置"));
        square(row,t,19);detail.addView(row);
    }
    static void open(Main a,String id){a.startActivity(new Intent(a,FamilyEditor.class).putExtra("id",id));}
    static void preview(Main a,Family f){
        if(!a.p.getBoolean("run",false)){a.tip("请先保存并连接电视");return;}
        ArrayList<String> labels=new ArrayList<>();ArrayList<Integer> kinds=new ArrayList<>();
        if((f.modes&4)!=0){labels.add("普通电话");kinds.add(3);}
        if((f.modes&1)!=0){labels.add("微信语音");kinds.add(1);}
        if((f.modes&2)!=0){labels.add("微信视频");kinds.add(2);}
        if(kinds.isEmpty()){a.tip("请先在编辑里开启一种提醒");return;}
        boolean loop=a.p.getBoolean("speech",true)&&FamilyMedia.file(a,f.clip)!=null;
        new AlertDialog.Builder(a).setTitle(loop?"循环预览 32 秒 · 回车结束":"在已连接的电视预览 8 秒")
            .setItems(labels.toArray(new String[0]),(d,i)->new Link.Target(a.p).sendFor(a,a.p,f.id,
                "test",UUID.randomUUID().toString(),f.alias,kinds.get(i),a::tip)).setNegativeButton("取消",null).show();
    }
    static void merge(Main a,Family f,List<Family> all){
        ArrayList<Family> options=new ArrayList<>();ArrayList<String> titles=new ArrayList<>();
        for(Family x:all)if(f.compatible(x)){options.add(x);titles.add(x.alias+"\n"+x.summary());}
        new AlertDialog.Builder(a).setTitle("哪一张也属于「"+f.alias+"」？")
            .setItems(titles.toArray(new String[0]),(d,i)->{
                Family other=options.get(i);
                new AlertDialog.Builder(a).setTitle("确认是同一位家人？")
                .setMessage(f.alias+"　"+f.summary()+"\n"+other.alias+"　"+other.summary()
                  +"\n\n合并后保留「"+f.alias+"」的称呼、姓名、照片和录音，缺少的资料从另一张卡补充。另一张卡及未选用的资料将被删除。")
                .setNegativeButton("取消",null).setPositiveButton("确认合并",(dialog,which)->{
                    List<Family> fresh=Family.load(a.p);
                    Family first=Family.find(fresh,f.id),second=Family.find(fresh,other.id);
                    if(first==null||second==null){a.tip("名单已变化，请重新选择");return;}
                    try{first.merge(second);fresh.remove(second);Family.save(a.p,fresh);}
                    catch(IllegalArgumentException bad){a.tip(bad.getMessage());return;}
                    FamilyMedia.cleanup(a,fresh);PhoneMonitor.refresh();a.updateCards();a.tip("已合并");
                }).show();
            }).setNegativeButton("取消",null).show();
    }
}






