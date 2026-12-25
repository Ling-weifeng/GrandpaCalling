package cn.qsd.probe;
class TimingTest {
 public static void main(String[] args){
  long[] ages={-1,0,450,3000,3001,15000};
  int n=0;
  for(long age:ages)for(int i=0;i<4;i++){
   boolean yes=Timing.decide(age,(i&1)>0,i>1).startsWith("实时");
   if(yes!=(i==3&&age>=0&&age<=3000))throw new AssertionError();
   n++;
  }
  System.out.println(n+" timing checks passed");
 }
}
