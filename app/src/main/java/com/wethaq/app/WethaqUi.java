package com.wethaq.app;

import android.content.Context;
import android.app.Activity;
import android.graphics.*;
import android.graphics.drawable.*;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class WethaqUi{
    private static final int GOLD=Color.rgb(238,199,91),GOLD_SOFT=Color.rgb(255,230,157),DARK=Color.rgb(5,18,30),PRESSED=Color.rgb(18,65,79),MUTED=Color.rgb(169,190,202),TEAL=Color.rgb(78,211,190);
    private static final ExecutorService AVATAR_EXECUTOR=Executors.newFixedThreadPool(3);
    private static final LruCache<String,Bitmap> AVATAR_CACHE=new LruCache<String,Bitmap>(4096){@Override protected int sizeOf(String key,Bitmap value){return Math.max(1,value.getByteCount()/1024);}};
    private static final Object CONTACT_INDEX_LOCK=new Object();
    private static String cachedContactOwner="";
    private static String cachedContactJson=null;
    private static Map<String,String> cachedContactIds=Collections.emptyMap();
    private static final Map<String,List<DrawableConsumer>> AVATAR_WAITERS=new HashMap<>();
    private static final String API=WethaqConfig.API;
    private WethaqUi(){}

    public static void apply(Activity a){
        Window w=a.getWindow();
        w.setStatusBarColor(Color.rgb(3,10,16));
        w.setNavigationBarColor(Color.rgb(2,7,12));
        int systemUiFlags=w.getDecorView().getSystemUiVisibility() & ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        if(Build.VERSION.SDK_INT>=26)systemUiFlags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        w.getDecorView().setSystemUiVisibility(systemUiFlags);
        View r=a.findViewById(android.R.id.content);
        if(r instanceof ViewGroup){
            r.setBackgroundResource(R.drawable.bg_wethaq);
            styleTree(a,(ViewGroup)r);
        }
    }

    private static void styleTree(Activity a,ViewGroup g){
        for(int i=0;i<g.getChildCount();i++){
            View v=g.getChildAt(i);
            if(v instanceof Button)styleButton((Button)v);
            else if(v instanceof EditText)styleField((EditText)v);
            else if(v instanceof TextView)styleText(a,(TextView)v);
            if(v instanceof ImageView)styleImage((ImageView)v);
            if(v instanceof ViewGroup)styleTree(a,(ViewGroup)v);
        }
    }

    private static void styleButton(Button b){
        if("wethaq_button".equals(b.getTag()))return;
        b.setTag("wethaq_button");
        b.setAllCaps(false);
        b.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        b.setMinHeight(dp(b,68));
        b.setMinimumHeight(dp(b,68));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(dp(b,14),0,dp(b,14),0);
        b.setGravity(Gravity.CENTER);
        b.setTextColor(Color.WHITE);
        b.setIncludeFontPadding(false);
        b.setBackgroundResource(R.drawable.bg_wethaq_button);
        b.setElevation(dp(b,6));
        b.setTranslationZ(dp(b,1));
        if(b.getContentDescription()==null||b.getContentDescription().length()==0)b.setContentDescription(b.getText());
    }

    private static void styleField(EditText e){
        if(Boolean.TRUE.equals(e.getTag()))return;
        e.setTag(Boolean.TRUE);
        e.setTextColor(Color.WHITE);
        e.setHintTextColor(MUTED);
        e.setBackgroundResource(R.drawable.bg_wethaq_field);
        e.setPadding(dp(e,14),0,dp(e,14),0);
        e.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        e.setMinHeight(dp(e,60));
        e.setSelectAllOnFocus(false);
    }

    private static void styleText(Activity a,TextView t){
        if(t.getText()==null)return;
        t.setIncludeFontPadding(true);
        if(t.getGravity()==0)t.setGravity(Gravity.CENTER_VERTICAL|Gravity.END);
        String s=t.getText().toString().trim();
        if(s.isEmpty()||Boolean.TRUE.equals(t.getTag()))return;

        if(s.equals("وَثاق")||s.equals("هوية رقمية آمنة")||t.getTextSize()>=dp(t,22)){
            t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
            t.setTextColor(s.equals("وَثاق")?GOLD:GOLD_SOFT);
            t.setShadowLayer(dp(t,5),0,dp(t,2),Color.argb(120,0,0,0));
        }

        String[] p=s.split("\n");
        String id="";
        if(p.length>=2&&p[1].trim().length()>=2)id=p[1].trim();
        else id=contactIdForName(a,s);
        if(id.isEmpty())return;
        t.setTag(Boolean.TRUE);
        setDefaultAvatar(t);
        String token=a.getSharedPreferences("wethaq",0).getString("token","");
        loadAvatarDrawable(id,token,d->t.post(()->{
            t.setCompoundDrawablesWithIntrinsicBounds(null,null,d,null);
            t.setCompoundDrawablePadding(dp(t,10));
        }));
    }

    private static void setDefaultAvatar(TextView t){
        t.setCompoundDrawablesWithIntrinsicBounds(null,null,placeholder(t),null);
    }

    private static Drawable placeholder(View v){
        GradientDrawable d=new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(Color.rgb(17,46,62));
        d.setStroke(dp(v,2),GOLD);
        d.setSize(dp(v,42),dp(v,42));
        return d;
    }

    private static void styleImage(ImageView v){
        if(v.getTag()!=null)return;
        v.setTag("wethaq_avatar_style");
        v.setScaleType(ImageView.ScaleType.CENTER_CROP);
    }

    private static int dp(View v,int n){
        return(int)(n*v.getResources().getDisplayMetrics().density+.5f);
    }

    public static View liveHero(Activity a,String headline,String subtitle){
        FrameLayout shell=new FrameLayout(a);
        shell.setTag("wethaq_live_hero");
        shell.setClipToOutline(true);
        GradientDrawable panel=new GradientDrawable();
        panel.setCornerRadius(dp(shell,24));
        panel.setStroke(dp(shell,1),Color.argb(170,229,193,71));
        panel.setColor(Color.rgb(5,16,25));
        shell.setBackground(panel);

        ImageView image=new ImageView(a);
        image.setTag("wethaq_live_image");
        image.setImageResource(R.drawable.profile_photo);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setAlpha(.98f);
        shell.addView(image,new FrameLayout.LayoutParams(-1,-1));

        ViewShade shade=new ViewShade(a);
        shell.addView(shade,new FrameLayout.LayoutParams(-1,-1));

        ImageView portrait=new ImageView(a);
        portrait.setTag("wethaq_live_portrait");
        portrait.setImageResource(R.drawable.profile_photo);
        portrait.setScaleType(ImageView.ScaleType.CENTER_CROP);
        portrait.setBackground(ovalBorder(portrait));
        portrait.setClipToOutline(true);
        portrait.setOutlineProvider(new ViewOutlineProvider(){
            @Override public void getOutline(View v,Outline o){o.setOval(0,0,v.getWidth(),v.getHeight());}
        });
        FrameLayout.LayoutParams pp=new FrameLayout.LayoutParams(dp(shell,76),dp(shell,76),Gravity.END|Gravity.TOP);
        pp.setMargins(0,dp(shell,14),dp(shell,14),0);
        shell.addView(portrait,pp);

        LinearLayout text=new LinearLayout(a);
        text.setOrientation(LinearLayout.VERTICAL);
        text.setGravity(Gravity.END);
        TextView h=new TextView(a);
        h.setText(headline);
        h.setTextColor(GOLD);
        h.setTextSize(27);
        h.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        h.setShadowLayer(dp(shell,5),0,dp(shell,2),Color.BLACK);
        h.setGravity(Gravity.END);
        TextView sub=new TextView(a);
        sub.setText(subtitle);
        sub.setTextColor(Color.WHITE);
        sub.setTextSize(14);
        sub.setGravity(Gravity.END);
        sub.setShadowLayer(dp(shell,4),0,dp(shell,2),Color.BLACK);
        text.addView(h,new LinearLayout.LayoutParams(-1,-2));
        text.addView(sub,new LinearLayout.LayoutParams(-1,-2));
        FrameLayout.LayoutParams tp=new FrameLayout.LayoutParams(-1,-2,Gravity.END|Gravity.BOTTOM);
        tp.setMargins(dp(shell,16),0,dp(shell,18),dp(shell,16));
        shell.addView(text,tp);

        TextView live=new TextView(a);
        live.setText("● وَثاق • اتصال حي");
        live.setTextColor(GOLD_SOFT);
        live.setTextSize(11);
        live.setGravity(Gravity.CENTER);
        live.setPadding(dp(shell,12),0,dp(shell,12),0);
        GradientDrawable lb=new GradientDrawable();
        lb.setColor(Color.argb(205,6,25,38));
        lb.setCornerRadius(dp(shell,20));
        lb.setStroke(dp(shell,1),Color.argb(165,229,193,71));
        live.setBackground(lb);
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-2,dp(shell,30),Gravity.START|Gravity.TOP);
        lp.setMargins(dp(shell,14),dp(shell,14),0,0);
        shell.addView(live,lp);

        AnimatorSet motion=new AnimatorSet();
        ObjectAnimator sx=ObjectAnimator.ofFloat(image,View.SCALE_X,1.0f,1.085f);
        ObjectAnimator sy=ObjectAnimator.ofFloat(image,View.SCALE_Y,1.0f,1.085f);
        ObjectAnimator tx=ObjectAnimator.ofFloat(image,View.TRANSLATION_X,-dp(shell,8),dp(shell,8));
        sx.setDuration(7600);sy.setDuration(7600);tx.setDuration(7600);
        sx.setRepeatMode(ObjectAnimator.REVERSE);sy.setRepeatMode(ObjectAnimator.REVERSE);tx.setRepeatMode(ObjectAnimator.REVERSE);
        sx.setRepeatCount(ObjectAnimator.INFINITE);sy.setRepeatCount(ObjectAnimator.INFINITE);tx.setRepeatCount(ObjectAnimator.INFINITE);
        motion.playTogether(sx,sy,tx);
        motion.start();

        final int[] localImages={R.drawable.wethaq_hero_trust,R.drawable.wethaq_hero_network,R.drawable.wethaq_hero_secure};
        Handler handler=new Handler(Looper.getMainLooper());
        final int[] index={0};
        final boolean[] started={false};
        Runnable[] cycle=new Runnable[1];
        cycle[0]=()->{
            if(!started[0])return;
            int next=(index[0]+1)%localImages.length;
            index[0]=next;
            image.animate().alpha(0f).setDuration(220).withEndAction(()->{
                if(!started[0])return;
                image.setImageResource(localImages[next]);
                image.setAlpha(0f);
                image.animate().alpha(.98f).setDuration(520).start();
            }).start();
            handler.postDelayed(cycle[0],7800);
        };
        shell.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
            @Override public void onViewAttachedToWindow(View v){
                if(started[0])return;
                started[0]=true;
                handler.postDelayed(cycle[0],1800);
            }
            @Override public void onViewDetachedFromWindow(View v){
                started[0]=false;
                handler.removeCallbacks(cycle[0]);
                motion.cancel();
            }
        });
        return shell;
    }

    private static GradientDrawable ovalBorder(View v){
        GradientDrawable d=new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(Color.argb(40,0,0,0));
        d.setStroke(dp(v,3),GOLD);
        return d;
    }

    private static Bitmap downloadBitmap(String url){
        HttpURLConnection c=null;
        try{
            c=(HttpURLConnection)new URL(url).openConnection();
            c.setConnectTimeout(7000);
            c.setReadTimeout(10000);
            c.setUseCaches(true);
            c.setRequestProperty("Accept","image/avif,image/webp,image/apng,image/*,*/*;q=0.8");
            c.setRequestProperty("User-Agent","Wethaq-Android/2.5");
            if(c.getResponseCode()!=200)return null;
            try(InputStream in=c.getInputStream()){
                return BitmapFactory.decodeStream(in);
            }
        }catch(Exception ignored){
            return null;
        }finally{
            if(c!=null)c.disconnect();
        }
    }

    private static final class ViewShade extends View{
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int[] gradientColors={Color.argb(45,0,0,0),Color.argb(105,0,0,0),Color.argb(220,2,9,15)};
        private final float[] gradientStops={0f,.48f,1f};
        private LinearGradient gradient;
        ViewShade(Context c){super(c);}
        @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
            super.onSizeChanged(w,h,oldW,oldH);
            gradient=h>0?new LinearGradient(0,0,0,h,gradientColors,gradientStops,Shader.TileMode.CLAMP):null;
            p.setShader(gradient);
        }
        @Override protected void onDraw(Canvas c){
            super.onDraw(c);
            if(gradient!=null)c.drawRect(0,0,getWidth(),getHeight(),p);
            p.setShader(null);
            p.setColor(Color.argb(85,229,193,71));
            c.drawCircle(getWidth()*0.16f,getHeight()*0.16f,getWidth()*0.13f,p);
        }
    }

    public static void loadAvatar(String id,String token,ImageView view){
        loadAvatarDrawable(id,token,d->view.post(()->view.setImageDrawable(d)));
    }

    public static void invalidateAvatar(String id){if(id!=null&&!id.trim().isEmpty())AVATAR_CACHE.remove(id);}

    private interface DrawableConsumer{void accept(Drawable d);}

    private static void loadAvatarDrawable(String id,String token,DrawableConsumer consumer){
        if(id==null||!id.matches("[A-Za-z0-9_]{3,120}")||token==null||token.isEmpty())return;
        Bitmap cached=AVATAR_CACHE.get(id);
        if(cached!=null){consumer.accept(new CircularBitmapDrawable(cached));return;}
        synchronized(AVATAR_WAITERS){
            cached=AVATAR_CACHE.get(id);
            if(cached!=null){consumer.accept(new CircularBitmapDrawable(cached));return;}
            List<DrawableConsumer> pending=AVATAR_WAITERS.get(id);
            if(pending!=null){pending.add(consumer);return;}
            pending=new ArrayList<>();
            pending.add(consumer);
            AVATAR_WAITERS.put(id,pending);
        }
        try{
            AVATAR_EXECUTOR.execute(()->{
                HttpURLConnection c=null;
                Drawable loaded=null;
                try{
                    c=(HttpURLConnection)new URL(API+"/api/users/"+URLEncoder.encode(id,"UTF-8")+"/avatar").openConnection();
                    c.setRequestProperty("Authorization","Bearer "+token);
                    c.setConnectTimeout(3500);
                    c.setReadTimeout(5000);
                    c.setUseCaches(true);
                    if(c.getResponseCode()==200){
                        ByteArrayOutputStream out=new ByteArrayOutputStream();
                        try(InputStream in=c.getInputStream()){
                            byte[] z=new byte[4096];int n;
                            while((n=in.read(z))!=-1)out.write(z,0,n);
                        }
                        String data=new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8)).optString("imageBase64","");
                        if(!data.isEmpty()){
                            byte[] raw=android.util.Base64.decode(data,android.util.Base64.DEFAULT);
                            Bitmap bm=BitmapFactory.decodeByteArray(raw,0,raw.length);
                            if(bm!=null){AVATAR_CACHE.put(id,bm);loaded=new CircularBitmapDrawable(bm);}
                        }
                    }
                }catch(Exception ignored){
                }finally{
                    if(c!=null)c.disconnect();
                    List<DrawableConsumer> pending;
                    synchronized(AVATAR_WAITERS){pending=AVATAR_WAITERS.remove(id);}
                    if(loaded!=null&&pending!=null)for(DrawableConsumer waiter:pending)try{waiter.accept(loaded);}catch(Exception ignored){}
                }
            });
        }catch(RuntimeException e){
            synchronized(AVATAR_WAITERS){AVATAR_WAITERS.remove(id);}
        }
    }

    public static String contactIdForName(android.content.Context c,String name){
        if(c==null||name==null||name.isEmpty())return "";
        try{
            android.content.SharedPreferences preferences=c.getSharedPreferences("wethaq",0);
            String owner=preferences.getString("wethaq_id","guest");
            String json=preferences.getString("saved_contacts_"+owner,"[]");
            Map<String,String> index;
            synchronized(CONTACT_INDEX_LOCK){
                if(!owner.equals(cachedContactOwner)||!json.equals(cachedContactJson)){
                    HashMap<String,String> rebuilt=new HashMap<>();
                    JSONArray contacts=new JSONArray(json);
                    for(int i=0;i<contacts.length();i++){
                        JSONObject item=contacts.optJSONObject(i);
                        if(item==null)continue;
                        String contactName=item.optString("name","");
                        String contactId=item.optString("wethaq_id","");
                        if(!contactName.isEmpty()&&!contactId.isEmpty()&&!rebuilt.containsKey(contactName))rebuilt.put(contactName,contactId);
                    }
                    cachedContactOwner=owner;
                    cachedContactJson=json;
                    cachedContactIds=rebuilt;
                }
                index=cachedContactIds;
            }
            String found=index.get(name);
            return found==null?"":found;
        }catch(Exception ignored){return "";}
    }

    private static final class CircularBitmapDrawable extends Drawable{
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        final BitmapShader sh;
        final Bitmap bm;
        CircularBitmapDrawable(Bitmap b){
            bm=b;
            sh=new BitmapShader(b,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP);
            p.setShader(sh);
        }
        protected void onBoundsChange(Rect r){
            float sc=Math.max(r.width()/(float)bm.getWidth(),r.height()/(float)bm.getHeight());
            Matrix m=new Matrix();
            m.setScale(sc,sc);
            m.postTranslate((r.width()-bm.getWidth()*sc)/2f,(r.height()-bm.getHeight()*sc)/2f);
            sh.setLocalMatrix(m);
        }
        public void draw(Canvas c){
            Rect r=getBounds();
            c.drawCircle(r.centerX(),r.centerY(),Math.min(r.width(),r.height())/2f-1,p);
        }
        public void setAlpha(int a){p.setAlpha(a);}
        public void setColorFilter(ColorFilter f){p.setColorFilter(f);}
        public int getOpacity(){return PixelFormat.TRANSLUCENT;}
        public int getIntrinsicWidth(){return 42;}
        public int getIntrinsicHeight(){return 42;}
    }
}
