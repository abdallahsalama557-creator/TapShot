package app.tapshot;

/** Separates two physical impacts from the ringing of a single impact. */
final class TapWindow {
    enum Event { SINGLE, DOUBLE, IGNORED }
    private long last=-1;
    Event accept(long now){
        if(last<0||now-last>550){last=now;return Event.SINGLE;}
        if(now-last<80)return Event.IGNORED;
        last=-1;return Event.DOUBLE;
    }
    void reset(){last=-1;}
}
