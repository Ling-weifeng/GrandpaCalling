package cn.qsd.probe;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** A discovered address is only a hint. Verify the TV before sending any call data. */
final class Transport {
    static final int PORT=18765;
    static final byte[] EMPTY="{}".getBytes(StandardCharsets.UTF_8);
    static final class ErrorCode extends IOException {
        final int code;
        ErrorCode(int c){super("HTTP "+c);code=c;}
    }
    static boolean local(String host){
        if(!host.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}"))return false;
        for(String n:host.split("\\."))if(Integer.parseInt(n)>255||(n.length()>1&&n.startsWith("0")))return false;
        return host.startsWith("192.168.")||host.startsWith("10.")||host.matches("172\\.(1[6-9]|2[0-9]|3[01])\\..+");
    }
    static String request(String host,String route,String tv,String nonce,String proof,byte[] data)throws IOException{
        HttpURLConnection c=(HttpURLConnection)new URL("http://"+host+":"+PORT+route).openConnection(Proxy.NO_PROXY);
        try{
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(1100);c.setReadTimeout(1800);c.setDoOutput(true);
            c.setRequestProperty("Content-Type","application/json");
            c.setRequestProperty("X-QSD",proof);
            c.setRequestProperty("X-TV",tv);
            c.setRequestProperty("X-Nonce",nonce);
            c.setFixedLengthStreamingMode(data.length);
            try(OutputStream out=c.getOutputStream()){out.write(data);}
            int code=c.getResponseCode();
            if(code!=200)throw new ErrorCode(code);
            try(InputStream in=c.getInputStream()){
                ByteArrayOutputStream out=new ByteArrayOutputStream();
                byte[] tmp=new byte[256];
                int n;
                while((n=in.read(tmp))!=-1){
                    if(out.size()+n>256)throw new IOException();
                    out.write(tmp,0,n);
                }
                return out.toString("UTF-8");
            }
        }finally{c.disconnect();}
    }
    static String pair(String host,String pin)throws IOException{
        String value=request(host,"/pair","","",pin,EMPTY);
        if(!value.matches("[a-f0-9]{32}\\.[a-f0-9]{64}\\.[a-zA-Z0-9-]{0,63}"))throw new IOException();
        return value;
    }
    final String tv,computer;
    private static final ThreadPoolExecutor dns=new ThreadPoolExecutor(0,1,15,TimeUnit.SECONDS,
        new SynchronousQueue<Runnable>(),r->{Thread t=new Thread(r,"TV-name");t.setDaemon(true);return t;});
    private final byte[] secret=new byte[32];
    Transport(String binding){
        tv=binding.substring(0,32);
        computer=binding.substring(98);
        for(int i=0;i<32;i++)secret[i]=(byte)Integer.parseInt(binding.substring(33+i*2,35+i*2),16);
    }
    private String sign(String prefix,byte[] data)throws IOException{
        try{
            Mac m=Mac.getInstance("HmacSHA256");
            m.init(new SecretKeySpec(secret,"HmacSHA256"));
            m.update(prefix.getBytes(StandardCharsets.US_ASCII));
            StringBuilder b=new StringBuilder();
            for(byte v:m.doFinal(data))b.append(Integer.toHexString(256+(v&255)).substring(1));
            return b.toString();
        }catch(GeneralSecurityException e){throw new IOException(e);}
    }
    final class Session {
        final String host,ticket;
        final boolean ready;
        Session(String h,String t,boolean r){host=h;ticket=t;ready=r;}
        void send(String route,byte[] data)throws IOException{
            request(host,route,tv,ticket,sign(route+":"+ticket+":",data),data);
        }
    }
    Session check(String host)throws IOException{
        String n=UUID.randomUUID().toString().replace("-","");
        String response=request(host,"/check",tv,n,sign("check:"+n,new byte[0]),EMPTY);
        String[] parts=response.split("\\.",-1);
        if(parts.length!=3||!parts[0].matches("[a-f0-9]{32}")||
                !parts[1].matches("ready|closed")||
                !MessageDigest.isEqual(parts[2].getBytes(StandardCharsets.US_ASCII),
                sign("tv:"+n+":"+parts[0]+"."+parts[1],new byte[0]).getBytes(StandardCharsets.US_ASCII)))throw new IOException();
        return new Session(host,parts[0],parts[1].equals("ready"));
    }
    static Set<InetAddress> broadcasts()throws IOException{
        Set<InetAddress> result=new LinkedHashSet<>();
        result.add(InetAddress.getByName("255.255.255.255"));
        try{
            Enumeration<NetworkInterface> nets=NetworkInterface.getNetworkInterfaces();
            while(nets!=null&&nets.hasMoreElements()){
                for(InterfaceAddress a:nets.nextElement().getInterfaceAddresses())
                    if(a.getBroadcast()!=null&&a.getAddress().isSiteLocalAddress())result.add(a.getBroadcast());
            }
        }catch(Exception ignored){}
        return result;
    }
    Session resolve(String host)throws IOException{
        try{return check(host);}
        catch(ErrorCode e){if(e.code==410)throw e;}
        catch(IOException unavailable){}
        // Resolve .local concurrently with the broadcast. A stalled resolver must not block calls.
        Future<InetAddress[]> lookup=null;
        if(!computer.isEmpty()){
            try{lookup=dns.submit(()->InetAddress.getAllByName(computer+".local"));}
            catch(RejectedExecutionException busy){}
        }
        try{return discover(broadcasts());}
        catch(ErrorCode denied){throw denied;}
        catch(IOException noUDP){
            if(lookup!=null){
                InetAddress[] candidates;
                try{candidates=lookup.get(450,TimeUnit.MILLISECONDS);}
                catch(Exception unavailable){throw noUDP;}
                int attempted=0;
                for(InetAddress a:candidates){
                    String ip=a.getHostAddress();
                    if(!local(ip)||host.equals(ip)||attempted++>=3)continue;
                    try{return check(ip);}
                    catch(ErrorCode e){if(e.code==410)throw e;}
                    catch(IOException ignored){}
                }
            }
            throw noUDP;
        }finally{if(lookup!=null)lookup.cancel(true);}
    }
    Session discover(Set<InetAddress> targets)throws IOException{
        try(DatagramSocket sock=new DatagramSocket()){
            sock.setBroadcast(true);
            byte[] message=("QSD15?"+tv).getBytes(StandardCharsets.US_ASCII);
            for(InetAddress to:targets){
                try{sock.send(new DatagramPacket(message,message.length,to,PORT));}
                catch(IOException ignored){}
            }
            long stop=System.nanoTime()+900000000L;
            Set<String> tried=new HashSet<>();
            while(System.nanoTime()<stop&&tried.size()<3){
                sock.setSoTimeout((int)Math.max(1,(stop-System.nanoTime())/1000000));
                DatagramPacket p=new DatagramPacket(new byte[128],128);
                sock.receive(p);
                String ip=p.getAddress().getHostAddress();
                if(p.getPort()!=PORT||!local(ip)||!("QSD15!"+tv).equals(
                    new String(p.getData(),0,p.getLength(),StandardCharsets.US_ASCII))||!tried.add(ip))continue;
                try{return check(ip);}
                catch(ErrorCode e){if(e.code==410)throw e;}
                catch(IOException ignored){}
            }
            throw new SocketTimeoutException();
        }
    }
}

