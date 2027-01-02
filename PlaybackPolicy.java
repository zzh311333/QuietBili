package local.quiet.bili;

final class PlaybackPolicy {
    static boolean hasNext(boolean enabled, int index, int size) {
        return enabled && index >= 0 && index + 1 < size;
    }
    static float verticalAdjustment(float distance,float height,float threshold){
        float movement=Math.max(0f,Math.abs(distance)-threshold);
        return Math.copySign(movement/Math.max(1f,height)*.45f,-distance);
    }

    static int resume(int position, int duration) {
        return position < 0 || (duration > 0 && position >= duration) ? 0 : position;
    }
    static int lowerQuality(int qn) {
        if (qn > 80) return 80;
        if (qn > 64) return 64;
        return qn > 32 ? 32 : 16;
    }
    static final int MAX_RECOVERY = 3;
    static long retryDelay(int step) { return 350L << Math.min(3, step); }
}
