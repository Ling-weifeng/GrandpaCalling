package cn.qsd.probe;

import android.app.Dialog;
import android.graphics.BitmapFactory;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.*;
import static cn.qsd.probe.Cards.*;
import static cn.qsd.probe.Ui.*;

final class Support {
    static void setup(Main a, LinearLayout page) {
        LinearLayout letter=stack(a,false);
        letter.setBackground(panel(a,PAPER,22));
        pad(letter,18,16);
        space(page,letter,8);

        LinearLayout greeting=stack(a,true);
        square(greeting,icon(a,"grandpa",0),40);
        TextView title=text(a,"谢谢你来这里",21,INK,true);
        pad(title,10,0);
        flex(greeting,title);
        letter.addView(greeting);
        paragraph(a,letter,"有时候，打电话回家，只是想问一句「吃饭了吗？」");
        paragraph(a,letter,"长辈在客厅看电视，手机却在里屋响。我做「爷爷来了」，是想让他们抬头就能看见谁打来了。少漏接一通电话，就能多聊几句家常。");
        paragraph(a,letter,"如果它帮到了你和家人，你也愿意支持我继续改进它，可以请我喝杯茶。金额随心，所有功能都能免费使用。");
        TextView sign=text(a,"愿你们常常通话，慢慢聊。",16,0xffa24c0e,true);
        sign.setGravity(Gravity.END);
        space(letter,sign,14);

        LinearLayout choices=stack(a,true);
        rowButton(choices,action(a,"微信收款码",false,v->showCode(a,"微信","support_wechat")));
        rowButton(choices,action(a,"支付宝收款码",false,v->showCode(a,"支付宝","support_alipay")));
        space(page,choices,18);
        TextView hint=text(a,"可用另一台设备扫码，或截图后在对应应用的「扫一扫」中从相册选择。",14,MUTED,false);
        space(page,hint,8);
    }

    private static void paragraph(Main a, LinearLayout parent, String content) {
        TextView paragraph=text(a,content,16,INK,false);
        paragraph.setLineSpacing(a.dp(3),1);
        space(parent,paragraph,9);
    }

    private static void showCode(Main a,String method,String resource) {
        // Decode only the selected card while the dialog is visible.
        Dialog dialog=new Dialog(a,android.R.style.Theme_Material_Light_NoActionBar);
        LinearLayout body=stack(a,false);
        body.setBackgroundColor(CREAM);
        pad(body,14,12);
        body.addView(center(a,method+"收款码",20,INK));
        ImageView image=new ImageView(a);
        image.setContentDescription("作者的"+method+"收款码");
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int id=a.getResources().getIdentifier(resource,"raw",a.getPackageName());
        BitmapFactory.Options options=new BitmapFactory.Options();
        options.inSampleSize=2;
        image.setImageBitmap(BitmapFactory.decodeResource(a.getResources(),id,options));
        body.addView(image,new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,0,1));
        space(body,action(a,"关闭",false,v->dialog.dismiss()),12);
        dialog.setContentView(body);
        dialog.show();
    }
}
