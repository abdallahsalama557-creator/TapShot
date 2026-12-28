package app.tapshot;

public class TapWindowTest {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args){
        TapWindow t=new TapWindow();
        check(t.accept(1000)==TapWindow.Event.SINGLE);
        check(t.accept(1040)==TapWindow.Event.IGNORED);
        check(t.accept(1200)==TapWindow.Event.DOUBLE);
        check(t.accept(1300)==TapWindow.Event.SINGLE);
        check(t.accept(1900)==TapWindow.Event.SINGLE);
        check(t.accept(2450)==TapWindow.Event.DOUBLE);
        check(t.accept(2600)==TapWindow.Event.SINGLE);
        check(t.accept(2679)==TapWindow.Event.IGNORED);
        check(t.accept(2680)==TapWindow.Event.DOUBLE);
        t.accept(3000);t.reset();
        check(t.accept(3100)==TapWindow.Event.SINGLE);
        System.out.println("TapWindow tests passed");
    }
}
