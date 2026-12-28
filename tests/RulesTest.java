package io.github.donghfu.checkin;

public class RulesTest {
    static int count;
    static void check(boolean ok) {
        if(!ok) throw new AssertionError("case "+(count+1));
        count++;
    }
    public static void main(String[] args) {
        for(String id:new String[]{"lkw","o7y"}) {
            check(Rules.title(id,"消息","消息",true));
            check(Rules.title(id,"消息(7)","消息",true));
            check(Rules.title(id,"工作台","工作台",true));
            check(!Rules.title(id,"工作台","工作台",false));
        }
        check(!Rules.title("icd","工作台","工作台",true));
        check(!Rules.title("o7y","消息通知","消息",true));
        check(Rules.action("ce7","上班",true,true)==1);
        check(Rules.action("ce7","下班",true,true)==2);
        check(Rules.action("other","上班",true,true)==0);
        check(Rules.action("ce7","上班",true,false)==0);
        check(Rules.action("ce7","下班",false,true)==0);
        check(Rules.action("ce7","下班时间",true,true)==0);
        check(Rules.action("","上班打卡",true,true)==1);
        check(Rules.action("","下班打卡",true,true)==2);
        check(Rules.action("","下班打卡",false,true)==0);
        System.out.println(count+" matching tests passed");
    }
}
