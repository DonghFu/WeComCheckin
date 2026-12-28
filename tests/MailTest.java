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
        String encoded=msg.split("\r\n\r\n")[1];
        check(new String(Base64.getMimeDecoder().decode(encoded),StandardCharsets.UTF_8).equals(unknown.body));
        for(String line:encoded.split("\r\n"))check(line.length()<=76);
        System.out.println(RulesTest.count+" mail tests passed");
    }
}
