package local.quiet.bili;

import android.app.AlertDialog;
import android.graphics.Color;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.util.*;

final class CommentPanel extends LinearLayout {
    final Main app;
    final PlayerPage player;
    final TextView commentHeader;
    final LinearLayout commentList;
    boolean commentsExpanded,commentsLoaded;
    AlertDialog replies;

    CommentPanel(PlayerPage player) {
        super(player.app);
        this.player=player;
        app=player.app;
        setOrientation(VERTICAL);
        android.graphics.drawable.GradientDrawable background=app.pill(0xff121e30);
        background.setCornerRadius(aDp(18));
        setBackground(background);
        commentHeader=new TextView(app);
        commentHeader.setTextColor(0xffcccccc);
        commentHeader.setTextSize(13);
        commentHeader.setPadding(aDp(14),aDp(12),aDp(14),aDp(12));
        commentHeader.setOnClickListener(v->toggle());
        addView(commentHeader,-1,-2);
        commentList=new LinearLayout(app);
        commentList.setOrientation(VERTICAL);
        commentList.setVisibility(GONE);
        addView(commentList,-1,-2);
        updateCount();
    }

    void updateCount(){
        commentHeader.setText("精选评论 ("+BiliApi.formatCount(player.replyCount)+")  "+(commentsExpanded?"▴":"▾"));
    }

    void close(){if(replies!=null)replies.dismiss();}
    private int aDp(int value){return app.dp(value);}

    private void paintCommentLike(TextView button, BiliApi.CommentItem c) {
        boolean replyDialog=Boolean.TRUE.equals(button.getTag());
        int color=c.liked?(replyDialog?JingliDialog.highlight(app):player.accent):
            (replyDialog?JingliDialog.soft(app):0xffa6b8cd);
        button.setSelected(c.liked);
        button.setText(BiliApi.formatCount(c.likes));
        button.setTextColor(color);
        button.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(color));
        button.setContentDescription((c.liked ? "取消点赞" : "点赞") + "，" + c.uname + "的评论，" + c.likes + "个赞");
    }

    private void toggleCommentLike(TextView button, BiliApi.CommentItem c) {
        if (!button.isEnabled() || player.released || player.aid <= 0 || c.rpid <= 0) return;
        if (!app.api.isLoggedIn()) {
            Toast.makeText(app, "请先在收藏页登录 B 站账号", Toast.LENGTH_SHORT).show();
            return;
        }
        long video = player.aid;
        boolean target = !c.liked;
        button.setEnabled(false);
        button.setAlpha(0.55f);
        new Thread(() -> {
            boolean success;
            try {
                app.api.likeComment(video, c.rpid, target);
                success = true;
            } catch (Exception e) {
                success = false;
            }
            final boolean confirmed = success;
            app.runOnUiThread(() -> {
                if (player.released || player.aid != video) return;
                button.setEnabled(true);
                button.setAlpha(1f);
                if (confirmed) {
                    c.setLiked(target);
                    paintCommentLike(button, c);
                } else {
                    Toast.makeText(app, "评论操作未确认，请检查网络或登录状态", Toast.LENGTH_SHORT).show();
                }
            });
        }).start();
    }

    private TextView commentLikeButton(BiliApi.CommentItem c,boolean replyDialog) {
        TextView button = new TextView(app);
        button.setTag(replyDialog);
        android.graphics.drawable.Drawable thumb = app.getDrawable(R.drawable.action_like).mutate();
        thumb.setBounds(0, 0, aDp(16), aDp(16));
        button.setCompoundDrawables(thumb, null, null, null);
        button.setCompoundDrawablePadding(aDp(5));
        button.setGravity(Gravity.CENTER);
        button.setTextSize(12);
        button.setPadding(aDp(10), 0, aDp(6), 0);
        button.setMinWidth(aDp(56));
        button.setMinHeight(aDp(44));
        button.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x38fb7299), null, app.pill(Color.WHITE)));
        paintCommentLike(button, c);
        if (c.rpid > 0) button.setOnClickListener(v -> toggleCommentLike(button, c));
        return button;
    }

    void toggle() {
        commentsExpanded = !commentsExpanded;
        player.refreshEngageBar();
        updateCount();
        commentList.setVisibility(commentsExpanded ? VISIBLE : GONE);
        loadIfExpanded();
    }

    void loadIfExpanded(){
        if (commentsExpanded && !commentsLoaded && player.aid > 0) {
            commentsLoaded = true;
            commentList.removeAllViews();
            TextView loading = new TextView(app);
            loading.setText("正在加载精选评论…");
            loading.setTextColor(0xff888888);
            loading.setTextSize(12);
            loading.setPadding(aDp(14), aDp(10), aDp(14), aDp(12));
            commentList.addView(loading);
            new Thread(() -> {
                List<BiliApi.CommentItem> list = app.api.getTopComments(player.aid);
                app.runOnUiThread(() -> {
                    if (player.released) return;
                    commentList.removeAllViews();
                    if (list.isEmpty()) {
                        TextView empty = new TextView(app);
                        empty.setText("暂无热门评论");
                        empty.setTextColor(0xff777777);
                        empty.setTextSize(12);
                        empty.setPadding(aDp(14), aDp(10), aDp(14), aDp(12));
                        commentList.addView(empty);
                        return;
                    }
                    for (BiliApi.CommentItem c : list) addComment(commentList,c,true);
                });
            }).start();
        }
    }

    private void addComment(LinearLayout target,BiliApi.CommentItem comment,boolean allowReplies){
        View divider=new View(app);
        divider.setBackgroundColor(0x18ffffff);
        target.addView(divider,-1,1);
        LinearLayout item=new LinearLayout(app);
        item.setOrientation(VERTICAL);
        item.setPadding(aDp(14),0,aDp(10),aDp(12));
        LinearLayout head=new LinearLayout(app);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView picture=player.avatar(26);
        LinearLayout.LayoutParams picturePos=new LinearLayout.LayoutParams(aDp(26),aDp(26));
        picturePos.rightMargin=aDp(8);
        head.addView(picture,picturePos);
        player.loadAvatar(picture,comment.avatar);
        TextView name=new TextView(app);
        name.setText((comment.pinned?"[置顶] ":"")+comment.uname);
        name.setTextColor(comment.pinned?(target==commentList?player.accent:JingliDialog.highlight(app)):
            (target==commentList?0xffa6b8cd:JingliDialog.soft(app)));
        name.setTextSize(13);
        name.setSingleLine();
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setGravity(Gravity.CENTER_VERTICAL);
        name.setOnLongClickListener(v->player.copyText("评论作者",comment.uname));
        head.addView(name,new LinearLayout.LayoutParams(0,aDp(44),1));
        head.addView(commentLikeButton(comment,target!=commentList),-2,-2);
        item.addView(head,-1,-2);

        TextView body=new TextView(app);
        body.setText(comment.content);
        body.setTextColor(target==commentList?0xffeeeeee:JingliDialog.ink(app));
        body.setTextSize(14);
        body.setOnLongClickListener(v->player.copyText("评论",comment.content));
        item.addView(body,-1,-2);

        LinearLayout footer=new LinearLayout(app);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        if(comment.published>0){
            TextView date=new TextView(app);
            date.setText(new java.text.SimpleDateFormat("yyyy-MM-dd",Locale.getDefault())
                .format(new Date(comment.published*1000L)));
            date.setTextSize(11);
            date.setTextColor(target==commentList?0xffa6b8cd:JingliDialog.soft(app));
            footer.addView(date);
        }
        if(allowReplies&&comment.replies>0){
            TextView replies=player.makeHeaderText(comment.replies+" 条回复 ›",12,v->openReplies(comment));
            replies.setTextColor(player.accent);
            replies.setPadding(aDp(12),0,aDp(12),0);
            footer.addView(replies,-2,aDp(44));
        }
        if(footer.getChildCount()>0){
            footer.setPadding(0,aDp(5),0,0);
            item.addView(footer,-1,-2);
        }
        target.addView(item,-1,-2);
    }

    private void openReplies(BiliApi.CommentItem root){
        ScrollView scroll=new ScrollView(app);
        LinearLayout list=new LinearLayout(app);
        list.setOrientation(VERTICAL);
        list.setBackgroundColor(JingliDialog.surface(app));
        scroll.addView(list);
        AlertDialog dialog=new JingliDialog(app).setTitle("评论回复").setView(scroll)
            .setNegativeButton("关闭",null).show();
        replies=dialog;
        addComment(list,root,false);
        fetchReplies(dialog,list,root,1);
    }

    private void fetchReplies(AlertDialog dialog,LinearLayout list,BiliApi.CommentItem root,int page){
        TextView next=player.makeHeaderText("正在加载回复…",13,null);
        next.setTextColor(JingliDialog.soft(app));
        list.addView(next,-1,aDp(48));
        long video=player.aid;
        new Thread(()->{
            List<BiliApi.CommentItem> fetched;
            try{fetched=app.api.commentReplies(video,root.rpid,page);}
            catch(Exception e){fetched=null;}
            List<BiliApi.CommentItem> rows=fetched;
            app.runOnUiThread(()->{
                if(player.released||!dialog.isShowing())return;
                list.removeView(next);
                if(rows!=null)for(BiliApi.CommentItem item:rows)addComment(list,item,false);
                if(rows==null||rows.size()==20){
                    TextView retry=player.makeHeaderText(rows==null?"读取失败，点此重试":"继续加载回复",13,v->{
                        list.removeView(v);
                        fetchReplies(dialog,list,root,rows==null?page:page+1);
                    });
                    retry.setTextColor(JingliDialog.highlight(app));
                    list.addView(retry,-1,aDp(48));
                }else if(rows.isEmpty()&&page==1){
                    next.setText("暂无可见回复");
                    list.addView(next,-1,aDp(48));
                }
            });
        },"comment-replies").start();
    }

}
