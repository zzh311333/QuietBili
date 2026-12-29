package local.quiet.bili;

import android.view.View;
import android.view.ViewGroup;

// Keep the same card and bitmap instances on rotation. Measure each row by its tallest title.
final class VideoGrid extends ViewGroup {
    final Main app;
    int columns,cell;
    VideoGrid(Main a){super(a);app=a;}
    @Override protected void onMeasure(int ws,int hs){
        int width=MeasureSpec.getSize(ws),gap=app.dp(12);
        columns=Math.max(1,Math.min(6,(width+gap)/app.dp(164)));
        cell=Math.max(1,(width-(columns-1)*gap)/columns);
        int y=0,row=0;
        for(int i=0;i<getChildCount();i++){
            View child=getChildAt(i);
            child.measure(MeasureSpec.makeMeasureSpec(cell,MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED));
            row=Math.max(row,child.getMeasuredHeight());
            if((i+1)%columns==0 || i==getChildCount()-1){
                y+=row+app.dp(16);
                row=0;
            }
        }
        setMeasuredDimension(width,y);
    }
    @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
        int y=0,row=0;
        for(int i=0;i<getChildCount();i++){
            View child=getChildAt(i);
            int x=i%columns*(cell+app.dp(12));
            int h=child.getMeasuredHeight();
            child.layout(x,y,x+cell,y+h);
            row=Math.max(row,h);
            if((i+1)%columns==0){y+=row+app.dp(16);row=0;}
        }
    }
}
