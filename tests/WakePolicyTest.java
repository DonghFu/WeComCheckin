package io.github.donghfu.checkin;
import static io.github.donghfu.checkin.WakePolicy.Action.*;
import static io.github.donghfu.checkin.RulesTest.check;
public class WakePolicyTest {
    public static void main(String[] args){
        check(WakePolicy.decide(true,false,false,false,false,false,false)==READY);
        check(WakePolicy.decide(true,false,false,true,false,false,false)==READY);
        check(WakePolicy.decide(false,true,false,false,false,false,false)==WAKE);
        check(WakePolicy.decide(false,false,false,false,false,false,false)==WAKE);
        check(WakePolicy.decide(false,true,false,false,true,false,false)==WAIT);
        check(WakePolicy.decide(true,true,false,false,true,false,false)==DISMISS_SWIPE);
        check(WakePolicy.decide(true,true,false,false,true,true,false)==WAIT);
        check(WakePolicy.decide(true,false,false,false,true,true,false)==READY);
        check(WakePolicy.decide(true,true,false,true,true,false,false)==STOP);
        check(WakePolicy.decide(false,false,false,true,false,false,false)==STOP);
        check(WakePolicy.decide(true,false,true,false,true,false,false)==STOP);
        check(WakePolicy.decide(true,false,false,false,true,true,true)==STOP);
        for(int d=0;d<=3;d++){
            check(!WakePolicy.canContinue(true,d,true));
            check(!WakePolicy.canContinue(false,d,false));
            check(WakePolicy.canContinue(false,d,true)==(d==1||d==2));
        }
        System.out.println(RulesTest.count+" wake tests passed");
    }
}
