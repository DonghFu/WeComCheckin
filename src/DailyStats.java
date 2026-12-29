package io.github.donghfu.checkin;

import android.view.accessibility.AccessibilityNodeInfo;
import java.util.*;
import java.util.regex.*;

/** WeCom daily report. Never treat the left-hand shift requirement as a punch. */
final class DailyStats {
    private static final Pattern MONTH=Pattern.compile("([0-9]{4})年([0-9]{1,2})月");
    private static final Pattern ROW=Pattern.compile("^(正常|早退|迟到|外勤|补卡|异常|已打卡|打卡正常|已补卡|打卡成功|迟到[0-9]+分钟|早退[0-9]+分钟)\\(("+Punch.TIME+")\\)$");
    static final class Entry {
        final int direction;
        final String required,actual,status;
        Entry(int direction,String required,String actual,String status){
            this.direction=direction;this.required=required;this.actual=actual;this.status=status;
        }
        String text(){
            return (direction==1?"上班":"下班")+" · "+status+
                (actual.isEmpty()?"":"　实际 "+actual)+"　企微要求 "+required;
        }
    }
    final List<Entry> entries=new ArrayList<>();
    boolean daily,heading,invalid,monthMatches,sunday;
    boolean collapsed;
    AccessibilityNodeInfo today,dayTab,expand;
    boolean canExpand(){
        return daily && collapsed && sunday && monthMatches && expand!=null && !invalid;
    }
    static int index(Calendar day){
        Calendar first=(Calendar)day.clone();
        first.set(Calendar.DAY_OF_MONTH,1);
        return first.get(Calendar.DAY_OF_WEEK)-Calendar.SUNDAY+day.get(Calendar.DAY_OF_MONTH)-1;
    }
    static Entry decode(String name,String required,String result){
        int direction=name.matches("上班([（(].*[）)])?")?1:name.matches("下班([（(].*[）)])?")?2:0;
        if(direction==0 || !Punch.CLOCK.matcher(required).matches())return null;
        if(result.isEmpty())return new Entry(direction,required,"","未显示打卡记录");
        String compact=Punch.compact(result).replace('（','(').replace('）',')');
        // WeCom may append a separate action label to a status in the same text node.
        compact=compact.replaceFirst("[|｜]处理异常$","");
        Matcher match=ROW.matcher(compact);
        if(match.matches())return new Entry(direction,required,match.group(2),match.group(1));
        if(compact.matches("未打卡|缺卡|缺勤|未到时间|无需打卡|待打卡|休息|旷工"))
            return new Entry(direction,required,"",compact);
        return null;
    }
    private static String field(AccessibilityNodeInfo row,String key,int depth,List<String> values){
        if(!WeComPage.visible(row) || depth<0)return "";
        if(key.equals(WeComPage.id(row)) && row.getText()!=null)values.add(row.getText().toString().trim());
        if(depth>0)for(int i=0;i<Math.min(row.getChildCount(),12);i++)
            field(row.getChild(i),key,depth-1,values);
        return values.size()==1?values.get(0):values.isEmpty()?"":"!";
    }
    private void readRow(AccessibilityNodeInfo name,String label){
        AccessibilityNodeInfo row=name;
        for(int i=0;i<3 && row!=null;i++)row=row.getParent();
        if(!WeComPage.visible(row) || !"lr2".equals(WeComPage.id(row))){invalid=true;return;}
        String required=field(row,"dgt",3,new ArrayList<>());
        String result=field(row,"n64",4,new ArrayList<>());
        Entry entry=decode(label,required,result);
        if(entry==null || entries.size()>=4){invalid=true;return;}
        entries.add(entry);
    }
    void observe(AccessibilityNodeInfo n,String id,String text,Calendar day){
        switch(id){
            case "o7i":daily="统计".equals(text);break;
            case "atx":if("日".equals(text))dayTab=n;break;
            case "nye":heading|=text.startsWith("上下班打卡");break;
            case "c0s":sunday="日".equals(text);break;
            case "au9":
                Matcher m=MONTH.matcher(text);
                monthMatches=m.matches() && Integer.parseInt(m.group(1))==day.get(Calendar.YEAR)
                    && Integer.parseInt(m.group(2))==day.get(Calendar.MONTH)+1;
                break;
            case "c0b":
                if(n.isEnabled() && n.isClickable() && n.getChildCount()==1 &&
                        "c0c".equals(WeComPage.id(n.getChild(0)))){
                    if(expand!=null)invalid=true;
                    expand=n;
                }
                break;
            case "c1o":
                if(n.getChildCount()!=1)return;
                AccessibilityNodeInfo grid=n.getChild(0);
                if(!WeComPage.visible(grid) || !"android.widget.GridView".contentEquals(String.valueOf(grid.getClassName())))return;
                if(grid.getChildCount()==7){collapsed=true;return;}
                int position=index(day);
                if(grid.getChildCount()<28 || position>=grid.getChildCount())return;
                AccessibilityNodeInfo cell=grid.getChild(position);
                if(WeComPage.visible(cell) && cell.isClickable())today=cell;
                break;
            case "idb":if(text.startsWith("上班")||text.startsWith("下班"))readRow(n,text);break;
            default:break;
        }
    }
    boolean valid(){
        if(invalid || collapsed || !heading || !daily || !monthMatches || !sunday || today==null)return false;
        if(entries.size()!=2 && entries.size()!=4)return false;
        for(int i=0;i<entries.size();i++)if(entries.get(i).direction!=1+i%2)return false;
        return true;
    }
    Entry forSlot(int slot){
        if(!valid())return null;
        if(entries.size()==4)return entries.get(slot);
        return entries.get(slot%2);
    }
    String summary(){
        StringBuilder result=new StringBuilder();
        for(Entry e:entries){
            if(result.length()>0)result.append("\n");
            result.append(e.text());
        }
        return result.toString();
    }
}
