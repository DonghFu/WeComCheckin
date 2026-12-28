package io.github.donghfu.checkin;
import java.io.*;
import java.util.Base64;
import java.nio.charset.StandardCharsets;
import static io.github.donghfu.checkin.RulesTest.check;

public final class MailTest {
    static final Mail.Account A=new Mail.Account("sender@163.com","demo+notify@example.org","test-only");
    static final Mail.Notice TEST=new Mail.Notice(Mail.Outcome.TEST,0,"",0);
    static final String HELLO="220 hi\r\n250-demo\r\n250 AUTH LOGIN\r\n334 user\r\n334 pass\r\n";
    static final String SENDER=HELLO+"235 ok\r\n250 sender\r\n";
    static final String DATA=SENDER+"250 ok\r\n354 start\r\n";
    static String run(String replies)throws IOException{
        StringWriter out=new StringWriter();
        Mail.exchange(new BufferedReader(new StringReader(replies)),out,A,TEST);
        return out.toString();
    }
    static boolean reject(String responses,String reason){
        try{run(responses);return false;}catch(IOException e){
            return e instanceof Mail.Rejected && e.getMessage().contains(reason)
                && !e.getMessage().contains("sensitive");
        }
    }
    static boolean bad(String from,String to,String password){
        try{new Mail.Account(from,to,password);return false;}catch(IllegalArgumentException e){return true;}
    }
    public static void main(String[] args)throws Exception{
        check(A.host.equals("smtp.163.com"));
        check(Mail.host("x@BUAA.edu.cn").equals("smtp.buaa.edu.cn"));
        check(Mail.host("x@qq.com").equals("smtp.qq.com"));
        check(Mail.host("x@126.com").equals("smtp.126.com"));
        check(bad("x@example.com",A.to,A.password));
        check(bad(A.from,A.to+"\r\nBcc: x@example.org",A.password));
        check(bad(A.from,"x@example.org,y@example.org",A.password));
        check(bad("x..y@163.com",A.to,A.password));
        check(bad(A.from,A.to," "));
        check(bad(A.from,"x@-host.net",A.password));
        check(reject(HELLO+"535 sensitive\r\n","认证失败"));
        check(reject(SENDER+"550 sensitive\r\n","收件地址"));
        check(reject(DATA+"554 sensitive\r\n","拒收邮件"));
        check(reject("421 sensitive\r\n","421"));
        try{run(HELLO);check(false);}catch(IOException e){check(true);}
        String out=run(DATA+"250 accepted\r\n");
        check(out.startsWith("EHLO localhost\r\nAUTH LOGIN\r\n"));
        check(out.contains("MAIL FROM:<"+A.from+">\r\nRCPT TO:<"+A.to+">\r\nDATA\r\n"));
        check(!out.contains(A.password) && out.endsWith("\r\n.\r\nQUIT\r\n"));
        check(run(SENDER+"251 forward\r\n354 data\r\n250 ok\r\n").contains("QUIT"));
        check(TEST.subject.contains("测试") && TEST.body.contains("没有提交打卡"));
        Mail.Notice success=new Mail.Notice(Mail.Outcome.SUCCESS,1,"新提示",0);
        Mail.Notice unknown=new Mail.Notice(Mail.Outcome.UNKNOWN,2,"需核对",0);
        Mail.Notice failed=new Mail.Notice(Mail.Outcome.FAILED,2,"未解锁",0);
        check(success.subject.contains("上班打卡成功"));
        check(unknown.subject.contains("下班结果待确认") && !unknown.subject.contains("成功"));
        check(failed.subject.contains("下班任务失败") && failed.body.contains("未解锁"));
        String msg=Mail.message(A,unknown);
        check(!msg.contains(A.password) && msg.contains("Subject: =?UTF-8?B?"));
        String report="已刷新企微今日统计\n企微统计 · 上次同步 2026-01-05 10:07:31\n"
            +"上班 · 正常　实际 08:26　企微要求 08:30\n下班 · 未显示打卡记录　企微要求 18:00\n\n"
            +"助手设置\n计划已开启\n每周 一 二 三 四 五\n上午上班 08:25\n下午下班 18:10\n下次执行 2026-01-05 18:10";
        Mail.Notice result=new Mail.Notice("结果",report,0);
        check(result.body.contains("\r\n\r\n| 班次 |"));
        check(result.body.contains("| 上班 | **08:26** | 08:30 | 正常 |"));
        check(result.body.contains("| 下班 | **—** | 18:00 | 未显示打卡记录 |"));
        check(result.html.contains("<table") && result.html.contains("<strong>08:26</strong>"));
        check(!result.html.contains("<strong>18:00</strong>"));
        check(result.html.contains("下次执行") && result.html.contains("08:25"));
        check(success.html.contains("上班打卡成功") && failed.html.contains("未解锁"));
        check(unknown.html.contains("结果待确认") && !unknown.html.contains("打卡成功"));
        check(TEST.html.contains("没有提交打卡") && !TEST.html.contains("QQ 私聊指令"));
        Mail.Notice unsafe=new Mail.Notice("状态","刷新失败 · 缓存\n<img src=x> & [链接](x)\r\n设备 | 名称",0);
        check(!unsafe.html.contains("<img") && unsafe.html.contains("&lt;img src=x&gt; &amp;"));
        check(unsafe.body.contains("**刷新失败 · 缓存**") && !unsafe.body.contains("<img"));
        check(unsafe.body.contains("设备 \\| 名称"));
        check(!Mail.message(A,unknown).equals(msg));
        for(Mail.Notice note:new Mail.Notice[]{TEST,success,unknown,failed,result,unsafe}){
            String wire=Mail.message(A,note);
            check(wire.contains("Content-Type: multipart/alternative;"));
            String boundary=wire.split("boundary=\"")[1].split("\"")[0];
            String[] parts=wire.split("--"+boundary);
            check(parts.length==4 && parts[3].equals("--\r\n"));
            check(parts[1].contains("text/plain; charset=UTF-8") && parts[2].contains("text/html; charset=UTF-8"));
            for(int i=1;i<=2;i++){
                String encoded=parts[i].split("\r\n\r\n")[1];
                check(new String(Base64.getMimeDecoder().decode(encoded),StandardCharsets.UTF_8)
                    .equals(i==1?note.body:note.html));
                boolean valid=true;
                for(String line:encoded.split("\r\n"))valid&=line.length()<=76;
                check(valid);
            }
        }
        System.out.println(RulesTest.count+" mail tests passed");
    }
}
