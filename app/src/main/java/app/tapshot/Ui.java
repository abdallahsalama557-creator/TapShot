package app.tapshot;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.widget.TextView;
import android.view.Gravity;

final class Ui {
    static final int BG=0xff0b1220, CARD=0xff131e30, LINE=0xff26364b, TEXT=0xfff1f5fb,
        MUTED=0xffa2b1c5, MINT=0xff55e5bd, DARK=0xff08251f;
    static int dp(Context c, float n) { return Math.round(n*c.getResources().getDisplayMetrics().density); }
    static GradientDrawable box(int color, float radius, Context c, int stroke) {
        GradientDrawable d=new GradientDrawable();
        d.setColor(color); d.setCornerRadius(dp(c,radius));
        if(stroke!=0) d.setStroke(dp(c,1),stroke);
        return d;
    }
    static TextView label(Context c,String s,int size,int color,boolean bold) {
        TextView t=new TextView(c); t.setText(Copy.text(c,s)); t.setTextSize(size); t.setTextColor(color);
        t.setTypeface(Typeface.create(bold?"sans-serif-medium":"sans-serif",Typeface.NORMAL));
        t.setIncludeFontPadding(false); return t;
    }
    static final class Icon extends View {
        final String kind; final int color; final Paint p=new Paint(1);
        Icon(Context c,String kind,int color){super(c);this.kind=kind;this.color=color;}
        @Override protected void onDraw(Canvas cv){
            float s=Math.min(getWidth(),getHeight())/24f;
            cv.save(); cv.translate((getWidth()-24*s)/2,(getHeight()-24*s)/2); cv.scale(s,s);
            p.setColor(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.8f);
            p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
            switch(kind){
                case "frame":
                    cv.drawLine(4,9,4,4,p);cv.drawLine(4,4,9,4,p);
                    cv.drawLine(15,4,20,4,p);cv.drawLine(20,4,20,9,p);
                    cv.drawLine(4,15,4,20,p);cv.drawLine(4,20,9,20,p);
                    cv.drawLine(15,20,20,20,p);cv.drawLine(20,20,20,15,p);
                    p.setStyle(Paint.Style.FILL);cv.drawCircle(12,12,3,p);break;
                case "voice":
                    cv.drawRoundRect(9,3,15,14,3,3,p);
                    cv.drawArc(5,7,19,18,0,180,false,p);cv.drawLine(12,18,12,21,p);
                    cv.drawLine(8,21,16,21,p);break;
                case "tap":
                    cv.drawCircle(12,10,4,p);cv.drawArc(4,2,20,18,195,150,false,p);
                    cv.drawLine(12,15,12,21,p);break;
                case "history":
                    cv.drawRoundRect(3,4,21,20,3,3,p);
                    cv.drawCircle(8,9,1.5f,p);
                    Path q=new Path();q.moveTo(4,17);q.lineTo(10,12);q.lineTo(13,15);q.lineTo(17,10);q.lineTo(21,15);cv.drawPath(q,p);break;
                case "play":
                    p.setStyle(Paint.Style.FILL);Path a=new Path();a.moveTo(8,4);a.lineTo(20,12);a.lineTo(8,20);a.close();cv.drawPath(a,p);break;
                case "stop":
                    p.setStyle(Paint.Style.FILL);cv.drawRoundRect(5,5,19,19,3,3,p);break;
                case "back":
                    cv.drawLine(5,12,20,12,p);cv.drawLine(5,12,11,6,p);cv.drawLine(5,12,11,18,p);break;
            }
            cv.restore();
        }
    }
    static final class Hero extends View {
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        Hero(Context c){super(c);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        @Override protected void onDraw(Canvas cv){
            float sc= getResources().getDisplayMetrics().density;
            cv.save();cv.translate(getWidth()/2f,getHeight()/2f);cv.scale(sc,sc);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1);
            for(int i=0;i<5;i++){
                p.setColor((0x34-i*5)<<24 | 0x0055e5bd);
                cv.drawCircle(0,0,28+i*10,p);
            }
            p.setColor(0xff55e5bd);p.setStrokeWidth(2);p.setStrokeCap(Paint.Cap.ROUND);
            cv.drawArc(-69,-69,69,69,208,40,false,p);
            cv.drawArc(-55,-55,55,55,22,48,false,p);
            cv.save();cv.rotate(-13);
            p.setStyle(Paint.Style.FILL);p.setColor(0xff183b46);
            cv.drawRoundRect(-23,-47,23,47,9,9,p);
            p.setStyle(Paint.Style.STROKE);p.setColor(0xff69dfc4);p.setStrokeWidth(1.6f);
            cv.drawRoundRect(-23,-47,23,47,9,9,p);
            p.setColor(0xff427a7b);cv.drawRoundRect(-17,-40,-7,-21,4,4,p);
            cv.drawCircle(-12,-34,2,p);cv.drawCircle(-12,-27,2,p);
            p.setColor(MINT);p.setStrokeWidth(1.5f);
            cv.drawCircle(2,4,10,p);cv.drawCircle(2,4,5,p);
            p.setStyle(Paint.Style.FILL);cv.drawCircle(2,4,2,p);
            cv.restore();
            p.setColor(MINT);p.setStyle(Paint.Style.FILL);cv.drawCircle(62,-39,3,p);
            p.setColor(0xff388d85);cv.drawCircle(-59,38,2.5f,p);
            cv.restore();
        }
    }
}
