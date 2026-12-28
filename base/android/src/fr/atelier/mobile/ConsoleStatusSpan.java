package fr.atelier.mobile;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ReplacementSpan;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** In the live console, reserve the measured width of three dots on every row,
 * regardless of Android fallback fonts. Check and clock are drawn as text-coloured paths. */
final class ConsoleStatusSpan extends ReplacementSpan {
    private static final Pattern ROW=Pattern.compile("(?m)^[0-9]{2}:[0-9]{2}:[0-9]{2} (\\.\\.\\.| [ix!✓◷] ) ");
    private final String symbol;
    private Paint icon;private Path path;
    private ConsoleStatusSpan(String symbol){this.symbol=symbol;}
    static CharSequence render(String content){
        SpannableString display=new SpannableString(content);
        Matcher m=ROW.matcher(content);
        while(m.find())display.setSpan(new ConsoleStatusSpan(m.group(1).trim()),m.start(1),m.end(1),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return display;
    }
    private static int cellWidth(Paint paint){return Math.max(1,(int)Math.ceil(paint.measureText("...")));}
    @Override public int getSize(Paint paint,CharSequence text,int start,int end,Paint.FontMetricsInt fm){return cellWidth(paint);}
    @Override public void draw(Canvas canvas,CharSequence text,int start,int end,float x,int top,int y,int bottom,Paint paint){
        float width=cellWidth(paint),cx=x+width/2f;
        if(!"✓".equals(symbol)&&!"◷".equals(symbol)){
            canvas.drawText(symbol,cx-paint.measureText(symbol)/2f,y,paint);
            return;
        }
        float cy=y+(paint.ascent()+paint.descent())/2f,r=Math.min(paint.getTextSize()*0.43f,width/2f-1f);
        if(icon==null)icon=new Paint();icon.set(paint);icon.setAntiAlias(true);icon.setStyle(Paint.Style.STROKE);icon.setStrokeWidth(Math.max(1f,paint.getTextSize()*0.08f));
        icon.setStrokeCap(Paint.Cap.ROUND);icon.setStrokeJoin(Paint.Join.ROUND);
        if(path==null)path=new Path();else path.reset();
        if("✓".equals(symbol)){
            path.moveTo(cx-r*.75f,cy);path.lineTo(cx-r*.15f,cy+r*.55f);path.lineTo(cx+r*.85f,cy-r*.68f);
        }else{
            canvas.drawCircle(cx,cy,r,icon);path.moveTo(cx,cy-r*.58f);path.lineTo(cx,cy);path.lineTo(cx+r*.55f,cy);
        }
        canvas.drawPath(path,icon);
    }
}
