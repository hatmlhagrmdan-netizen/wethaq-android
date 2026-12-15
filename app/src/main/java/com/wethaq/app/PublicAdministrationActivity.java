package com.wethaq.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.ImageView;
import android.widget.Toast;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONObject;

public final class PublicAdministrationActivity extends Activity {
    private static final String API=WethaqConfig.API;
    private static final int GOLD=Color.rgb(238,199,91);
    private static final int GOLD_SOFT=Color.rgb(255,230,157);
    private static final int NAVY=Color.rgb(5,18,30);
    private static final int PANEL=Color.rgb(12,30,43);
    private static final int MUTED=Color.rgb(169,190,202);
    private static final int TEAL=Color.rgb(78,211,190);
    private LinearLayout body;

    private int dp(int v){return(int)(v*getResources().getDisplayMetrics().density+.5f);}
    private TextView text(String s,float size,int color){
        TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);
        t.setPadding(dp(14),dp(10),dp(14),dp(10));t.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        t.setLineSpacing(dp(2),1.0f);return t;
    }
    private LinearLayout panel(){
        LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(14),dp(12),dp(14),dp(14));
        GradientDrawable d=new GradientDrawable();d.setColor(PANEL);d.setCornerRadius(dp(20));
        d.setStroke(dp(1),Color.rgb(67,111,121));box.setBackground(d);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=dp(12);box.setLayoutParams(p);
        return box;
    }
    private Button button(String s){
        Button b=new Button(this);b.setText(s);b.setTextColor(Color.WHITE);b.setTextSize(15);
        b.setAllCaps(false);b.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        b.setBackgroundResource(R.drawable.bg_wethaq_button);b.setMinHeight(dp(58));
        b.setStateListAnimator(null);return b;
    }
    @Override public void onCreate(Bundle b){super.onCreate(b);build();loadPublicAdministration();}
    private void build(){
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14),dp(12),dp(14),dp(12));root.setBackgroundResource(R.drawable.bg_wethaq);
        TextView title=text("وَثاق | الإدارة العامة",23,GOLD);title.setGravity(Gravity.CENTER);
        title.setTypeface(Typeface.DEFAULT,Typeface.BOLD);root.addView(title,new LinearLayout.LayoutParams(-1,dp(60)));
        TextView intro=text("تعرّف على المناصب، وحدود الصلاحيات، ورسوم الاشتراك السنوي قبل اختيار المنصب.",14,MUTED);
        intro.setGravity(Gravity.CENTER);root.addView(intro);
        Button access=button("🔐 دخول لوحة المنصب");
        root.addView(access,new LinearLayout.LayoutParams(-1,dp(58)));
        access.setOnClickListener(v->startActivity(new Intent(this,AdminAccessActivity.class)));
        ScrollView sc=new ScrollView(this);sc.setFillViewport(true);
        body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);
        sc.addView(body);root.addView(sc,new LinearLayout.LayoutParams(-1,0,1));
        Button back=button("رجوع");root.addView(back,new LinearLayout.LayoutParams(-1,dp(58)));
        back.setOnClickListener(v->finish());setContentView(root);
    }
    private void loadPublicAdministration(){
        request("GET","/api/admin/structure",null,(code,raw)->{
            if(code<200||code>=300){showLoadError("تعذر تحميل بيانات الإدارة من الخادم.");return;}
            try{
                JSONObject z=new JSONObject(raw);JSONArray roles=z.optJSONArray("roles");
                body.removeAllViews();
                body.addView(WethaqUi.liveHero(this,"الإدارة العامة في وَثاق","صلاحيات واضحة • اشتراك شفاف • إدارة مسؤولة"),
                    new LinearLayout.LayoutParams(-1,dp(188)));
                LinearLayout heading=panel();
                heading.addView(text("المناصب والصلاحيات ورسوم الاشتراك",19,GOLD));
                heading.addView(text("اضغط على أي منصب لقراءة مهامه وطريقة الاشتراك به.",14,MUTED));
                body.addView(heading);
                if(roles==null||roles.length()==0){body.addView(panelMessage("لا توجد بيانات للمناصب حاليًا."));return;}
                for(int i=0;i<roles.length();i++){
                    JSONObject role=roles.optJSONObject(i);if(role==null)continue;
                    addRoleCard(role);
                }
                LinearLayout membersHeading=panel();membersHeading.addView(text("الشاغلون الحاليون للمناصب",19,GOLD));
                membersHeading.addView(text("الأسماء والصور المعروضة هي للمناصب المشغولة حاليًا فقط.",13,MUTED));
                body.addView(membersHeading);
                for(int i=0;i<roles.length();i++){
                    JSONObject role=roles.optJSONObject(i);if(role==null)continue;
                    JSONArray members=role.optJSONArray("members");
                    if(members==null||members.length()==0)continue;
                    LinearLayout group=panel();
                    group.addView(text(role.optString("icon","👤")+" "+role.optString("label","منصب إداري"),17,GOLD_SOFT));
                    for(int j=0;j<members.length();j++){
                        JSONObject m=members.optJSONObject(j);if(m==null)continue;
                        group.addView(memberRow(
                            role.optString("label","منصب إداري"),role.optString("icon","👤"),
                            m.optString("name","غير متوفر"),m.optString("wethaq_id",""),
                            m.optString("appointedAt","غير متوفر"),m.optString("appointedBy","")
                        ));
                        if(j<members.length()-1)group.addView(new android.view.View(this),new LinearLayout.LayoutParams(-1,dp(8)));
                    }
                    body.addView(group);
                }
                LinearLayout note=panel();
                note.addView(text("تنبيه الخصوصية",16,GOLD));
                note.addView(text("لا تعرض هذه اللوحة سنة الميلاد أو الرقم الشخصي أو رمز المنصب السري. ولا يتم تفعيل أي منصب مدفوع قبل مراجعة التحويل واعتماده من المؤسس.",13,MUTED));
                body.addView(note);
            }catch(Exception e){showLoadError("تعذر قراءة بيانات الإدارة.");}
        });
    }
    private void addRoleCard(JSONObject role){
        String key=role.optString("role","");
        String label=role.optString("label","منصب إداري");
        String icon=role.optString("icon","👤");
        int count=role.optInt("activeCount",0),capacity=role.optInt("capacity",-1);
        boolean enabled=role.optBoolean("subscriptionEnabled",false);
        long price=role.optLong("priceSyp",0);
        LinearLayout box=panel();
        box.addView(text(icon+"  "+label,19,GOLD));
        String occupancy="الإشغال الحالي: "+count+(capacity<0?"":" من "+capacity);
        box.addView(text(occupancy,13,MUTED));
        if("founder".equals(key))box.addView(text("منصب تأسيسي، لا يُطرح باشتراك مدفوع.",14,TEAL));
        else if(enabled&&price>0)box.addView(text("رسوم الاشتراك السنوي: "+formatMoney(price)+" ليرة سورية",16,GOLD_SOFT));
        else box.addView(text("رسوم الاشتراك: لم يفعّل المؤسس هذا المنصب للاشتراك حاليًا.",13,MUTED));
        JSONArray permissions=role.optJSONArray("permissions");
        if(permissions!=null&&permissions.length()>0){
            StringBuilder preview=new StringBuilder("أبرز الصلاحيات: ");
            for(int i=0;i<Math.min(2,permissions.length());i++){
                if(i>0)preview.append(" • ");
                preview.append(permissions.optString(i));
            }
            box.addView(text(preview.toString(),13,Color.WHITE));
        }
        Button details=button("عرض الصلاحيات وطريقة الاشتراك");
        box.addView(details);details.setOnClickListener(v->showRoleDetails(role));
        box.setOnClickListener(v->showRoleDetails(role));
        body.addView(box);
    }
    private String formatMoney(long amount){
        return String.format(java.util.Locale.US,"%,d",amount);
    }
    private void showRoleDetails(JSONObject role){
        String key=role.optString("role","");
        String label=role.optString("label","منصب إداري");
        String icon=role.optString("icon","👤");
        JSONArray permissions=role.optJSONArray("permissions");
        boolean enabled=role.optBoolean("subscriptionEnabled",false);
        long price=role.optLong("priceSyp",0);
        StringBuilder details=new StringBuilder();
        details.append(icon).append(" ").append(label).append("\n\n");
        details.append("الصلاحيات والمهام:\n");
        if(permissions==null||permissions.length()==0)details.append("لا توجد صلاحيات تفصيلية منشورة لهذا المنصب.");
        else for(int i=0;i<permissions.length();i++)details.append("• ").append(permissions.optString(i)).append("\n");
        if("founder".equals(key)){
            details.append("\nهذا منصب تأسيسي ولا يُتاح للشراء أو الاشتراك.");
        }else if(enabled&&price>0){
            details.append("\nرسوم الاشتراك السنوي: ").append(formatMoney(price)).append(" ليرة سورية.");
            details.append("\n\nطريقة الدفع عبر شام كاش:");
            details.append("\n1. اضغط متابعة الاشتراك لإنشاء فاتورة باسم المنصب.");
            details.append("\n2. حوّل المبلغ إلى عنوان الاستقبال الظاهر في الفاتورة، وانسخ ملاحظة التحويل كما هي.");
            details.append("\n3. أدخل رقم العملية في وَثاق وأرسله للمراجعة.");
            details.append("\n4. يطابق المؤسس التحويل يدويًا داخل شام كاش؛ لا يُفعّل المنصب قبل الاعتماد.");
            details.append("\nصلاحية الفاتورة 30 دقيقة، ومدة المنصب سنة من تاريخ اعتماد الدفع.");
        }else{
            details.append("\n\nالاشتراك بهذا المنصب غير مفعّل حاليًا. يحدد المؤسس الرسوم ويفتح الاشتراك من لوحة التحكم.");
        }
        AlertDialog.Builder dialog=new AlertDialog.Builder(this)
            .setTitle("تفاصيل "+label)
            .setMessage(details.toString())
            .setNegativeButton("إغلاق",null);
        if(!"founder".equals(key)&&enabled&&price>0){
            dialog.setPositiveButton("متابعة الاشتراك",(d,w)->{
                Intent intent=new Intent(this,ShamCashPaymentActivity.class);
                intent.putExtra("subscription_role",key);
                startActivity(intent);
            });
        }
        dialog.show();
    }
    private TextView panelMessage(String s){
        TextView t=text(s,15,MUTED);t.setGravity(Gravity.CENTER);t.setBackgroundColor(PANEL);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=dp(12);t.setLayoutParams(p);return t;
    }
    private LinearLayout memberRow(String roleLabel,String roleIcon,String name,String id,String appointedAt,String appointedBy){
        LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL|Gravity.END);row.setPadding(dp(8),dp(8),dp(8),dp(8));
        GradientDrawable d=new GradientDrawable();d.setColor(NAVY);d.setCornerRadius(dp(14));
        d.setStroke(dp(1),Color.rgb(56,91,104));row.setBackground(d);
        ImageView avatar=new ImageView(this);avatar.setImageDrawable(defaultAvatar());avatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
        row.addView(avatar,new LinearLayout.LayoutParams(dp(54),dp(54)));
        LinearLayout details=new LinearLayout(this);details.setOrientation(LinearLayout.VERTICAL);details.setGravity(Gravity.END);
        TextView n=text((roleIcon==null||roleIcon.isEmpty()?"👤":roleIcon)+" "+roleLabel+" — "+name,15,Color.WHITE);
        n.setTypeface(Typeface.DEFAULT,Typeface.BOLD);details.addView(n);
        if(id!=null&&!id.trim().isEmpty()&&!"غير متوفر".equals(id))details.addView(text("معرف وَثاق: "+id,12,MUTED));
        details.addView(text("تولي المنصب: "+appointedAt,12,MUTED));
        if(appointedBy!=null&&!appointedBy.isEmpty())details.addView(text("عيّنه: "+appointedBy,12,MUTED));
        row.addView(details,new LinearLayout.LayoutParams(0,-2,1));
        String token=getSharedPreferences("wethaq",MODE_PRIVATE).getString("token","");
        if(!token.isEmpty()&&id!=null&&!id.trim().isEmpty()&&!"غير متوفر".equals(id))WethaqUi.loadAvatar(id,token,avatar);
        return row;
    }
    private android.graphics.drawable.Drawable defaultAvatar(){
        GradientDrawable d=new GradientDrawable();d.setShape(GradientDrawable.OVAL);
        d.setColor(Color.rgb(17,46,62));d.setStroke(dp(2),GOLD);d.setSize(dp(52),dp(52));return d;
    }
    private void showLoadError(String message){
        if(body!=null){body.removeAllViews();body.addView(panelMessage(message+"\nحاول تحديث الصفحة لاحقًا."));}
        Toast.makeText(this,message,Toast.LENGTH_LONG).show();
    }
    private void request(String method,String path,String body,Callback callback){
        new Thread(()->{
            HttpURLConnection c=null;
            try{
                c=(HttpURLConnection)new URL(API+path).openConnection();c.setRequestMethod(method);
                c.setConnectTimeout(10000);c.setReadTimeout(15000);c.setRequestProperty("Accept","application/json");
                int code=c.getResponseCode();InputStream in=code>=400?c.getErrorStream():c.getInputStream();
                ByteArrayOutputStream out=new ByteArrayOutputStream();
                if(in!=null){byte[] buf=new byte[4096];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);in.close();}
                String response=new String(out.toByteArray(),StandardCharsets.UTF_8);
                runOnUiThread(()->callback.done(code,response));
            }catch(Exception e){runOnUiThread(()->callback.done(0,"{}"));}
            finally{if(c!=null)c.disconnect();}
        }).start();
    }
    private interface Callback{void done(int code,String raw);}
}