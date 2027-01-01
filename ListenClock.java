package local.quiet.bili;

final class ListenClock {
    private long deadline;
    private boolean end;
    void set(int minutes,long now){
        end=minutes<0;
        deadline=minutes>0?now+60000L*minutes:0;
    }
    int remaining(long now){
        if(end)return -1;
        return (int)Math.max(0,(deadline-now+999)/1000);
    }
    boolean expire(long now){
        if(deadline==0 || now<deadline)return false;
        deadline=0;
        return true;
    }
    boolean finishEpisode(){
        boolean stop=end;
        end=false;
        return stop;
    }
    static int cue(double[] starts,int ms){
        int l=0,r=starts.length;
        while(l<r){
            int mid=(l+r)>>>1;
            if(starts[mid]<=ms/1000d)l=mid+1;else r=mid;
        }
        return l-1;
    }
}
