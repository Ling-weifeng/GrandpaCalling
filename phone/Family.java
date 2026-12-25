package cn.qsd.probe;

import android.content.SharedPreferences;
import java.util.*;

/** Keep the original listener indexes in the same preference transaction as the cards. */
final class Family {
    static final int VOICE=1, VIDEO=2, PHONE=4;
    static final String ORDER="family.order";
    final String id;
    String name="", alias="", phones="", wx="", photo="", clip="";
    int modes,resumeModes;
    Family(){this(UUID.randomUUID().toString());}
    private Family(String id){this.id=id;}
    String key(){return "family."+id+".";}
    String[] lines(){return phones.isEmpty()?new String[0]:phones.split("[,，;；\\n]+");}
    String summary(){
        ArrayList<String> rows=new ArrayList<>();
        if(!name.isEmpty())rows.add(name);
        for(String s:lines())rows.add("尾号 "+s.substring(Math.max(0,s.length()-4)));
        if(!wx.isEmpty())rows.add("微信 "+wx);
        return String.join(" · ",rows);
    }
    static Family find(List<Family> list,String id){
        for(Family f:list)if(f.id.equals(id))return f;
        return null;
    }
    static List<Family> load(SharedPreferences p) {
        List<Family> all=new ArrayList<>();
        if(!p.contains(ORDER)){
            // Never guess identity from a shared nickname, including exact duplicates.
            for(String n:new TreeSet<>(p.getStringSet("names",Collections.emptySet()))){
                Family f=new Family();f.wx=n;f.alias=p.getString("alias:"+n,n);
                f.modes=VOICE|VIDEO;all.add(f);
            }
            for(String line:p.getString(PhoneBook.KEY,"").split("\n")){
                if(line.trim().isEmpty())continue;
                String[] a=line.replace('＝','=').split("=",2);
                Family f=new Family();f.phones=PhoneBook.number(a[0]);f.alias=a[1].trim();
                f.modes=PHONE;all.add(f);
            }
            return all;
        }
        for(String id:p.getString(ORDER,"").split(",")){
            if(id.isEmpty())continue;
            Family f=new Family(id);String k=f.key();
            f.name=p.getString(k+"name",""); f.alias=p.getString(k+"alias","");
            f.phones=p.getString(k+"phones",""); f.wx=p.getString(k+"wx","");
            f.modes=p.getInt(k+"modes",0);
            f.resumeModes=p.getInt(k+"resume",0); f.photo=p.getString(k+"photo",""); f.clip=p.getString(k+"clip","");
            all.add(f);
        }
        return all;
    }

    void edit(String real,String label,String numbers,String remark,int flags){
        name=real.trim();alias=label.trim();wx=remark.trim();
        if(alias.isEmpty()||alias.length()>16)throw new IllegalArgumentException("请填写 1 到 16 字的电视称呼");
        if(java.text.Normalizer.normalize(alias,java.text.Normalizer.Form.NFKC).replaceAll("[^\\p{Nd}]","").length()>=5)
            throw new IllegalArgumentException("电视称呼请勿填写号码");
        if(name.length()>40||wx.length()>100)throw new IllegalArgumentException("姓名或微信备注过长");
        phones=numbers.trim();
        ArrayList<String> normalized=new ArrayList<>();
        for(String raw:lines()){
            if(raw.trim().isEmpty())continue;
            String n=PhoneBook.number(raw);
            if(n.isEmpty())throw new IllegalArgumentException("号码格式不正确，座机请带区号");
            normalized.add(n);
        }
        phones=String.join(",",normalized);
        if(phones.isEmpty()&&wx.isEmpty())throw new IllegalArgumentException("请填写电话号码或微信备注");
        resumeModes=0;
        modes=flags & ((phones.isEmpty()?0:PHONE)|(wx.isEmpty()?0:VOICE|VIDEO));
        if(!phones.isEmpty())PhoneBook.parse(normalized.get(0)+"="+alias);
    }

    boolean compatible(Family other){
        return !id.equals(other.id) && (wx.isEmpty()||other.wx.isEmpty())
            && (phones.isEmpty()||other.phones.isEmpty()||((modes^other.modes)&PHONE)==0);
    }
    void merge(Family other){
        if(!compatible(other))throw new IllegalArgumentException("两份资料的微信备注或电话开关有冲突");
        if(name.isEmpty())name=other.name;
        if(wx.isEmpty())wx=other.wx;
        if(photo.isEmpty())photo=other.photo;
        if(clip.isEmpty())clip=other.clip;
        if(!other.phones.isEmpty())phones=phones.isEmpty()?other.phones:phones+","+other.phones;
        modes|=other.modes;resumeModes|=other.resumeModes;
    }

    static void save(SharedPreferences p,List<Family> all){
        Set<String> seenWx=new HashSet<>(),seenNumbers=new HashSet<>(),names=new LinkedHashSet<>();
        ArrayList<String> order=new ArrayList<>(),book=new ArrayList<>();
        SharedPreferences.Editor e=p.edit();
        for(String k:p.getAll().keySet())
            if(k.startsWith("family.")||k.startsWith("alias:")||k.startsWith("wxId:")||k.startsWith("telId:"))e.remove(k);
        for(Family f:all){
            String k=f.key();order.add(f.id);
            if(!f.wx.isEmpty()){
                if(!seenWx.add(f.wx))throw new IllegalArgumentException("微信备注重复，请编辑或合并已有联系人");
                if((f.modes&3)!=0){
                    names.add(f.wx);e.putString("alias:"+f.wx,f.alias).putString("wxId:"+f.wx,f.id);
                }
            }
            for(String number:f.lines()){
                if(!seenNumbers.add(number))throw new IllegalArgumentException("号码重复，请编辑或合并已有联系人");
                if((f.modes&PHONE)!=0){
                    book.add(number+"="+f.alias);e.putString("telId:"+number,f.id);
                }
            }
            e.putString(k+"name",f.name).putString(k+"alias",f.alias).putString(k+"wx",f.wx)
                .putString(k+"phones",f.phones).putInt(k+"modes",f.modes).putInt(k+"resume",f.resumeModes)
                .putString(k+"photo",f.photo).putString(k+"clip",f.clip);
        }
        String rows=String.join("\n",book);
        PhoneBook.parse(rows);
        e.putString(ORDER,String.join(",",order)).putStringSet("names",names)
            .putString(PhoneBook.KEY,rows).putLong("generation",System.nanoTime()).apply();
    }

    static boolean allowed(SharedPreferences p,String wx,int type){
        String id=p.getString("wxId:"+wx,"");
        return id.isEmpty()?!p.contains(ORDER):(p.getInt("family."+id+".modes",0)&type)!=0;
    }
}


