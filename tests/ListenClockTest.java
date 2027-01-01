package local.quiet.bili;

public class ListenClockTest {
    public static void main(String[] args) {
        ListenClock clock = new ListenClock();
        long start = 5_000_000_000L;
        assert clock.remaining(start)==0;
        for(int minutes:new int[]{1,10,15,30,45,60,90,180}){
            clock.set(minutes,start);
            long end=start+minutes*60_000L;
            assert clock.remaining(start)==minutes*60;
            assert clock.remaining(end-1)==1;
            assert !clock.finishEpisode();
            assert !clock.expire(end-1);
            assert clock.expire(end);
            assert !clock.expire(end+1);
            assert clock.remaining(end+2)==0;
        }
        clock.set(10,start);
        clock.set(0,start+1000);
        assert !clock.expire(start+999999);
        clock.set(1,start);
        clock.set(-1,start+400);
        assert clock.remaining(start+999999)==-1;
        assert !clock.expire(start+999999);
        boolean stop=clock.finishEpisode();
        assert stop;
        assert !( !stop && PlaybackPolicy.hasNext(true,0,4));
        assert !clock.finishEpisode();
        clock.set(-1,start);
        clock.set(15,start);
        assert !clock.finishEpisode();
        double[] cues={.5,1.25,1.75,6.5,115.7,3600.123};
        assert ListenClock.cue(new double[0],0)==-1;
        assert ListenClock.cue(cues,0)==-1;
        assert ListenClock.cue(cues,500)==0;
        assert ListenClock.cue(cues,1249)==0;
        assert ListenClock.cue(cues,1250)==1;
        assert ListenClock.cue(cues,6500)==3;
        assert ListenClock.cue(cues,3_600_123)==5;
        assert ListenClock.cue(cues,1750)==2;
        System.out.println("Timer, end-of-episode override, cancellation and subtitle lookup passed.");
    }
}
