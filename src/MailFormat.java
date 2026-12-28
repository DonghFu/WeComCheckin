package io.github.donghfu.checkin;

import java.text.SimpleDateFormat;
import java.util.*;
import java.util.regex.*;

/** Compose Markdown and email-safe HTML from the same rows. No remote resources. */
final class MailFormat {
    private static final String GREEN="#12644e", RED="#a33130", AMBER="#925407", INK="#18352f";
    // Match the complete persisted DailyStats.Entry.text() row. Unknown formats stay visible as text.
    private static final Pattern SHIFT=Pattern.compile(
        "^(上班|下班) · ([^　]+)(?:　实际 ("+Punch.TIME+"))?　企微要求 ("+Punch.TIME+")$");
    private final StringBuilder md=new StringBuilder(), html=new StringBuilder();
    private final String accent;
    private boolean table;

    MailFormat(String title,long at,Mail.Outcome outcome){
        accent=outcome==Mail.Outcome.FAILED?RED:outcome==Mail.Outcome.UNKNOWN?AMBER:GREEN;
        String stamp=new SimpleDateFormat("yyyy-MM-dd HH:mm:ss z",Locale.CHINA).format(new Date(at));
        md.append("# ").append(markdown(title)).append("\n\n").append(stamp).append("\n\n");
        html.append("<!doctype html><html lang='zh-CN'><head><meta charset='utf-8'>")
            .append("<meta name='viewport' content='width=device-width,initial-scale=1'></head>")
            .append("<body style='margin:0;background:#f1f5f3;color:").append(INK)
            .append(";font:15px/1.6 Arial,sans-serif'><div style='max-width:560px;margin:12px auto;")
            .append("background:#fff;border-top:5px solid ").append(accent)
            .append(";border-radius:10px;padding:20px 16px;overflow-wrap:anywhere'>")
            .append("<div style='font-size:13px;color:#506b62'>打卡助手</div>")
            .append("<h1 style='font-size:23px;line-height:1.4;margin:3px 0;color:").append(accent)
            .append("'>").append(escape(title)).append("</h1>")
            .append("<div style='color:#587168;font-size:13px;margin-bottom:16px'>").append(stamp).append("</div>");
    }
    private static String escape(String s){
        return s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;")
            .replace("\"","&quot;").replace("'","&#39;");
    }
    private static String markdown(String s){
        return s.replace("\\","\\\\").replace("<","&lt;").replace(">","&gt;").replace("|","\\|")
            .replace("*","\\*").replace("_","\\_").replace("[","\\[").replace("`","\\`").replace("#","\\#");
    }
    private void section(String text){
        md.append("## ").append(markdown(text)).append("\n\n");
        html.append("<h2 style='font-size:16px;margin:20px 0 6px;border-top:1px solid #dfe9e5;padding-top:13px'>")
            .append(escape(text)).append("</h2>");
    }
    private void row(Matcher m){
        if(!table){
            table=true;
            md.append("\n| 班次 | 实际 | 企微要求 | 状态 |\n| --- | --- | --- | --- |\n");
            html.append("<table width='100%' cellspacing='0' cellpadding='0' style='border-collapse:collapse;")
                .append("text-align:left;font-size:14px'><thead><tr style='background:#edf5f1;color:#426158'>");
            for(String label:new String[]{"班次","实际","企微要求","状态"})
                html.append("<th scope='col' style='text-align:left;padding:7px 4px;white-space:nowrap'>").append(label).append("</th>");
            html.append("</tr></thead><tbody>");
        }
        String actual=m.group(3)==null?"—":m.group(3),status=m.group(2);
        md.append("| ").append(m.group(1)).append(" | **").append(actual).append("** | ")
            .append(m.group(4)).append(" | ").append(markdown(status)).append(" |\n");
        String color=status.equals("正常")?GREEN:status.matches(".*(迟到|早退|异常|缺卡|缺勤|旷工).*")?AMBER:INK;
        html.append("<tr>");
        for(String cell:new String[]{m.group(1),"<strong>"+actual+"</strong>",m.group(4),
                "<span style='color:"+color+"'>"+escape(status)+"</span>"})
            html.append("<td style='padding:10px 4px;border-bottom:1px solid #e4ece8'>").append(cell).append("</td>");
        html.append("</tr>");
    }
    private void endTable(){
        if(table){md.append("\n");html.append("</tbody></table>");table=false;}
    }
    private void line(String text,String color){
        String safe=escape(text);
        if(color!=null){
            md.append("\n**").append(markdown(text)).append("**\n\n");
            html.append("<p style='margin:8px 0;font-weight:bold;color:").append(color)
                .append("'>").append(safe).append("</p>");
        }else{
            md.append("- ").append(markdown(text)).append("\n");
            html.append("<div style='margin:3px 0'>").append(safe).append("</div>");
        }
    }
    MailFormat report(String report){
        boolean first=true;
        for(String s:report.replace("\r","").split("\n")){
            Matcher m=SHIFT.matcher(s);
            if(m.matches()){row(m);first=false;continue;}
            endTable();
            if(s.isEmpty()){md.append("\n");continue;}
            if(s.equals("助手设置") || s.startsWith("助手执行日志") || s.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")){
                md.append("\n");section(s);
            }else if(s.startsWith("企微统计 · 上次同步")){
                md.append("\n");section("企微统计");line(s.substring("企微统计 · ".length()),null);
            }else{
                if(s.startsWith("电量")){md.append("\n");section("设备状态");}
                String color=s.contains("失败")?RED:s.contains("请核对") || s.contains("待确认")?AMBER:
                    s.startsWith("企微实际时间") || s.startsWith("下次执行")?INK:
                    first && !s.startsWith("计划 ")?accent:null;
                line(s,color);
            }
            first=false;
        }
        endTable();
        return this;
    }
    void commands(){
        String[] lines=Query.HELP.split("\n");
        md.append("\n");section(lines[0]);
        for(int i=1;i<lines.length;i++){
            String[] fields=lines[i].split("　",2);
            md.append("- `").append(fields[0]).append("`");
            html.append("<div style='font-size:13px;margin:7px 0;color:#506b62'><code style='color:")
                .append(GREEN).append(";font-weight:bold;background:#edf5f1;padding:2px 4px'>")
                .append(escape(fields[0])).append("</code>");
            if(fields.length>1){
                md.append("　").append(markdown(fields[1]));
                html.append("　").append(escape(fields[1]));
            }
            md.append("\n");html.append("</div>");
        }
    }
    String markdown(){return md.toString().trim().replaceAll("\n{3,}","\n\n").replace("\n","\r\n");}
    String html(){return html+"</div></body></html>";}
}
