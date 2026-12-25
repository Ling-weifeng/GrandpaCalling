package cn.qsd.probe;

import android.content.Context;
import android.graphics.*;
import android.media.ExifInterface;
import android.net.Uri;
import android.util.Base64;
import java.io.*;
import java.nio.file.Files;
import java.util.*;

final class FamilyMedia {
    static final int MAX_PHOTO=131072, MAX_CLIP=384*1024;
    static final int CLIP_SECONDS=30;
    static File folder(Context c){return c.getDir("family_media",Context.MODE_PRIVATE);}
    static File fresh(Context c,String ext){return new File(folder(c),UUID.randomUUID().toString()+ext);}
    static File file(Context c,String key){
        if(key==null||!key.matches("[a-f0-9-]{36}\\.(jpg|m4a)"))return null;
        File f=new File(folder(c),key);
        return f.isFile()?f:null;
    }
    static void cleanStale(Context c,List<Family> cards){cleanup(c,cards,System.currentTimeMillis()-86400000);}
    static void cleanup(Context c,List<Family> cards){cleanup(c,cards,Long.MAX_VALUE);}
    private static void cleanup(Context c,List<Family> cards,long before){
        Set<String> used=new HashSet<>();
        for(Family f:cards){used.add(f.photo);used.add(f.clip);}
        File[] files=folder(c).listFiles();
        if(files!=null)for(File f:files)if(f.isFile()&&f.lastModified()<before&&!used.contains(f.getName()))f.delete();
    }
    static String data(File f,int limit){
        if(f==null||f.length()==0||f.length()>limit)return null;
        try{return Base64.encodeToString(Files.readAllBytes(f.toPath()),Base64.NO_WRAP);}
        catch(IOException ignored){return null;}
    }
    static Bitmap thumbnail(Context c,String name,int sample){
        File f=file(c,name);
        if(f==null)return null;
        BitmapFactory.Options o=new BitmapFactory.Options();o.inSampleSize=sample;
        return BitmapFactory.decodeFile(f.getPath(),o);
    }
    // Decode a bounded preview, orient it, crop to a square and discard source metadata.
    static String photo(Context c,Uri uri)throws IOException{
        if(!"content".equals(uri.getScheme()))throw new IOException();
        BitmapFactory.Options o=new BitmapFactory.Options();
        o.inJustDecodeBounds=true;
        try(InputStream in=c.getContentResolver().openInputStream(uri)){BitmapFactory.decodeStream(in,null,o);}
        if(o.outWidth<=0||o.outHeight<=0)throw new IOException();
        o.inJustDecodeBounds=false;o.inSampleSize=1;
        while(Math.max(o.outWidth,o.outHeight)/o.inSampleSize>1600)o.inSampleSize*=2;
        int orientation=1;
        try(InputStream in=c.getContentResolver().openInputStream(uri)){
            orientation=new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION,1);
        }catch(Exception ignored){}
        Bitmap original;
        try(InputStream in=c.getContentResolver().openInputStream(uri)){original=BitmapFactory.decodeStream(in,null,o);}
        if(original==null)throw new IOException();
        int w=original.getWidth(),h=original.getHeight(),s=Math.min(w,h);
        Matrix m=new Matrix();
        m.postTranslate(-w/2f,-h/2f);
        if(orientation==2||orientation==4||orientation==5||orientation==7)m.postScale(-1,1);
        switch(orientation){
            case 3:case 4:m.postRotate(180);break;
            case 5:case 8:m.postRotate(-90);break;
            case 6:case 7:m.postRotate(90);break;
        }
        m.postScale(400f/s,400f/s);m.postTranslate(200,200);
        Bitmap square=Bitmap.createBitmap(400,400,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(square);canvas.drawColor(Color.WHITE);
        canvas.drawBitmap(original,m,new Paint(Paint.FILTER_BITMAP_FLAG));original.recycle();
        File target=fresh(c,".jpg");
        for(int quality:new int[]{86,66,48}){
            try(OutputStream out=new FileOutputStream(target)){
                if(!square.compress(Bitmap.CompressFormat.JPEG,quality,out))throw new IOException();
            }
            if(target.length()<=MAX_PHOTO)return target.getName();
        }
        target.delete();throw new IOException();
    }
}
