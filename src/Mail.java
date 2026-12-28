package io.github.donghfu.checkin;

import android.util.Base64;
import java.io.*;
import java.net.*;
import javax.net.ssl.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.regex.Pattern;

/** Implicit TLS only. Never include server replies or credentials in status messages. */
final class Mail {
    static final String OK="发信服务器已接受，请查收收件箱或垃圾邮件";
    private static final Pattern ADDRESS=Pattern.compile(
        "[a-zA-Z0-9_+%-]+(?:[.][a-zA-Z0-9_+%-]+)*@(?:[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?[.])+[a-zA-Z]{2,63}");
    static boolean valid(String s){
        return s.length()<=254 && s.indexOf('@')<=64 && ADDRESS.matcher(s).matches();
    }
    static String host(String address){
        switch(address.substring(address.lastIndexOf('@')+1).toLowerCase(Locale.ROOT)){
            case "163.com":return "smtp.163.com";
            case "126.com":return "smtp.126.com";
            case "qq.com":return "smtp.qq.com";
            case "buaa.edu.cn":return "smtp.buaa.edu.cn";
            default:return null;
        }
    }
    static final class Account {
        final String from,to,password,host;
        Account(String from,String to,String password){
            if(!valid(from))throw new IllegalArgumentException("请填写完整的发件邮箱");
            host=host(from);
            if(host==null)throw new IllegalArgumentException("发件邮箱支持 163、126、QQ 和北航");
            if(!valid(to))throw new IllegalArgumentException("请填写一个有效的收件邮箱");
            if(password.trim().isEmpty() || password.length()>512)
                throw new IllegalArgumentException("请填写发件邮箱的 SMTP 授权码");
            this.from=from;this.to=to;this.password=password;
        }
    }
    enum Outcome { SUCCESS, FAILED, UNKNOWN, TEST }
    static final class Notice {
        final String subject,body,html;
        Notice(String query,String report,long at){
            subject="打卡助手 · "+query;
            String title=query.equals("结果")?"今日打卡结果":query.equals("状态")?"设备与打卡计划":query;
            MailFormat format=new MailFormat(title,at,null).report(report);
            format.commands();
            body=format.markdown();html=format.html();
        }
        Notice(Outcome outcome,int direction,String detail,long at){
            String title;
            if(outcome==Outcome.TEST){
                title="测试邮件";
                detail="邮箱测试成功。收到这封邮件表示收发链路可用。\n本次测试没有打开企业微信，也没有提交打卡。";
            }else{
                if(direction!=1 && direction!=2)throw new IllegalArgumentException();
                String shift=direction==1?"上班":"下班";
                String result=outcome==Outcome.SUCCESS?"打卡成功":outcome==Outcome.UNKNOWN?"结果待确认":"任务失败";
                title=shift+result;
                detail+="\n\n请以企业微信中的实际考勤记录为准。";
            }
            subject="打卡助手 · "+title;
            MailFormat format=new MailFormat(title,at,outcome).report(detail);
            if(outcome!=Outcome.TEST)format.commands();
            body=format.markdown();html=format.html();
        }
    }
    private static String b64(String value){
        return Base64.encodeToString(value.getBytes(StandardCharsets.UTF_8),Base64.NO_WRAP);
    }
    static String message(Account a,Notice n){
        String date=new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss Z",Locale.US).format(new Date());
        String boundary="checkin_"+UUID.randomUUID();
        StringBuilder out=new StringBuilder("From: <"+a.from+">\r\nTo: <"+a.to+">\r\nDate: "+date+
            "\r\nMessage-ID: <"+UUID.randomUUID()+"@"+a.from.split("@")[1]+">\r\nSubject: =?UTF-8?B?"+b64(n.subject)+
            "?=\r\nMIME-Version: 1.0\r\nContent-Type: multipart/alternative;\r\n boundary=\""+boundary+"\"\r\n\r\n");
        part(out,boundary,"plain",n.body);
        part(out,boundary,"html",n.html);
        return out.append("--").append(boundary).append("--\r\n").toString();
    }
    private static void part(StringBuilder out,String boundary,String type,String content){
        out.append("--").append(boundary).append("\r\nContent-Type: text/").append(type)
            .append("; charset=UTF-8\r\nContent-Transfer-Encoding: base64\r\n\r\n");
        String data=b64(content);
        for(int i=0;i<data.length();i+=76)out.append(data,i,Math.min(i+76,data.length())).append("\r\n");
    }
    static final class Rejected extends IOException {
        Rejected(String stage,int code){super(stage+"（SMTP "+code+"）");}
    }
    private static void expect(BufferedReader in,String stage,int expected,int alt)throws IOException{
        for(int k=0;k<64;k++){
            String s=in.readLine();
            if(s==null || s.length()<3 || !s.substring(0,3).matches("[0-9]{3}"))throw new IOException();
            int code=Integer.parseInt(s.substring(0,3));
            if(code!=expected && code!=alt)throw new Rejected(stage,code);
            if(s.length()==3 || s.charAt(3)==' ')return;
            if(s.charAt(3)!='-')throw new IOException();
        }
        throw new IOException();
    }
    private static void command(BufferedReader in,Writer out,String cmd,String stage,int code)throws IOException{
        out.write(cmd+"\r\n");out.flush();
        expect(in,stage,code,code==250 && cmd.startsWith("RCPT TO:")?251:code);
    }
    static void exchange(BufferedReader in,Writer out,Account a,Notice n)throws IOException{
        expect(in,"服务器不可用",220,220);
        command(in,out,"EHLO localhost","服务器握手失败",250);
        String auth="认证失败，请检查 SMTP 服务和授权码";
        command(in,out,"AUTH LOGIN",auth,334);
        command(in,out,b64(a.from),auth,334);
        command(in,out,b64(a.password),auth,235);
        command(in,out,"MAIL FROM:<"+a.from+">","发件地址被拒绝",250);
        command(in,out,"RCPT TO:<"+a.to+">","收件地址被拒绝",250);
        command(in,out,"DATA","服务器拒绝接收邮件",354);
        command(in,out,message(a,n)+".","服务器拒收邮件",250);
        // The final 250 already confirms acceptance. Don't retry on a broken QUIT.
        try{out.write("QUIT\r\n");out.flush();}catch(IOException ignored){}
    }
    static String send(Account a,Notice n){
        boolean accepted=false;
        try(Socket tcp=new Socket()){
            tcp.connect(new InetSocketAddress(a.host,465),10000);
            tcp.setSoTimeout(12000);
            SSLSocketFactory f=(SSLSocketFactory)SSLSocketFactory.getDefault();
            try(SSLSocket tls=(SSLSocket)f.createSocket(tcp,a.host,465,true)){
                tls.setSoTimeout(12000);
                SSLParameters params=tls.getSSLParameters();
                params.setEndpointIdentificationAlgorithm("HTTPS");
                tls.setSSLParameters(params);
                tls.startHandshake();
                exchange(new BufferedReader(new InputStreamReader(tls.getInputStream(),StandardCharsets.US_ASCII)),
                    new OutputStreamWriter(tls.getOutputStream(),StandardCharsets.US_ASCII),a,n);
                accepted=true;
            }
        }catch(Rejected e){return e.getMessage();}
        catch(SSLException e){if(!accepted)return "TLS 验证失败，请检查网络和设备时间";}
        catch(SocketTimeoutException e){if(!accepted)return "连接超时，请检查网络及 465 端口";}
        catch(UnknownHostException e){return "无法解析发信服务器，请检查网络";}
        catch(IOException | RuntimeException e){if(!accepted)return "连接中断或不可用，请检查联网权限及收件箱";}
        return OK;
    }
}
