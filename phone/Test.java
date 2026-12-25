package cn.qsd.probe;
import java.util.*;
public class Test {
 static int count;
 static void check(int expected,String pkg,String name,String body,boolean call,boolean full,boolean group){
 if(Rule.match(pkg,name,body,Collections.singleton("测试家人"),call,full,group)!=expected)throw new AssertionError(body);
 count++;
 }
 public static void main(String[] args){
 String wx=Rule.WX,a="测试家人",b="邀请你视频通话";
 check(2,wx,a,b,true,false,false);
 check(1,wx,a,"测试家人 邀请你进行语音通话",false,true,false);
 for(String t:new String[]{"","同事","测试家人2","微信"})check(0,wx,t,b,true,true,false);
 for(String s:new String[]{"[语音]","[视频]","通话中","已取消","未接来电","邀请你加入群聊","你好"})check(0,wx,a,s,true,true,false);
 check(0,wx,a,b,false,false,false);
 check(0,wx,a,b,true,true,true);
 check(0,"other",a,b,true,true,false);
 if(!Feature.tags("邀请你进行语音通话").contains("语音")||!Feature.tags("私人文字").equals("其他")||!Feature.tags("未接视频通话").contains("未接")||!Feature.tags("").equals("空")) throw new AssertionError();
 System.out.println("4 feature checks passed");
 System.out.println(count+" checks passed");
 }
}

