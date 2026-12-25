package org.guitargirlresuscitation.memorial;

import android.graphics.*;
import android.graphics.drawable.Drawable;

final class PanelGlyph extends Drawable {
    private final int id, size;
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    PanelGlyph(int kind,int color,int px){
        id=kind;size=px;p.setColor(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.6f);
        p.setStrokeJoin(Paint.Join.ROUND);
    }
    public int getIntrinsicWidth(){return size;}
    public int getIntrinsicHeight(){return size;}
    public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    public void setAlpha(int v){p.setAlpha(v);}
    public void setColorFilter(ColorFilter filter){p.setColorFilter(filter);}
    public void draw(Canvas c){
        c.save();c.translate(getBounds().left,getBounds().top);c.scale(size/24f,size/24f);
        Path path=new Path();
        switch(id){
            case 0:
                c.drawRect(2,8,22,12,p);c.drawRect(4,12,20,21,p);c.drawLine(12,8,12,21,p);
                path.moveTo(12,8);path.cubicTo(0,8,6,-4,12,8);path.cubicTo(18,-4,24,8,12,8);break;
            case 1:
                c.drawRect(3,6,21,20,p);c.drawRect(14,11,22,16,p);
                path.moveTo(3,6);path.lineTo(17,2);path.lineTo(17,6);break;
            case 2:
                for(int i=0;i<10;i++){
                    double angle=(i-2.5)*Math.PI/5;int r=i%2==0?10:5;
                    float x=12+(float)Math.cos(angle)*r,y=12+(float)Math.sin(angle)*r;
                    if(i==0)path.moveTo(x,y);else path.lineTo(x,y);
                }
                path.close();break;
            case 3:
                c.drawRect(3,5,21,21,p);c.drawLine(3,10,21,10,p);
                c.drawLine(8,2,8,7,p);c.drawLine(16,2,16,7,p);
                path.moveTo(8,15);path.lineTo(11,18);path.lineTo(16,13);break;
            default:
                path.moveTo(3,3);path.lineTo(17,3);path.lineTo(21,7);path.lineTo(21,21);path.lineTo(3,21);path.close();
                c.drawRect(7,3,15,9,p);c.drawRect(7,14,17,21,p);
        }
        c.drawPath(path,p);c.restore();
    }
}
