package com.wethaq.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import org.json.*;

public final class AdminAccessActivity extends Activity {
    private static final String API=WethaqConfig.API;
    private SharedPreferences prefs;
    private LinearLayout root,content;
    private String adminToken="",selectedUserId="",selectedAssignmentId="",selectedRole="";
    private String currentRole="";
    private JSONObject capabilities=new JSONObject();
    private EditText targetName,targetBirth;
    private TextView targetStatus;
    private EditText targetReason;

    private int gold(){return Color.rgb(212,175,55);}
    private int dp(int v){return(int)(v*getResources().getDisplayMetrics().density+.5f);}
    private TextView tv(String s,float z,int c){TextView t=new TextView(this);t.setText(s);t.setTextSize(z);t.setTextColor(c);t.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);t.setPadding(dp(12),dp(10),dp(12),dp(10));return t;}
    private EditText field(String hint){EditText e=new EditText(this);e.setHint(hint);e.setHintTextColor(Color.LTGRAY);e.setTextColor(Color.WHITE);e.setTextSize(17);e.setSingleLine(true);e.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);e.setPadding(dp(14),0,dp(14),0);e.setBackgroundResource(R.drawable.bg_wethaq_field);e.setMinHeight(dp(62));return e;}
    private Button btn(String s){Button b=new Button(this);b.setText(s);b.setTextColor(Color.WHITE);b.setTextSize(17);b.setAllCaps(false);b.setTypeface(Typeface.DEFAULT,Typeface.BOLD);b.setStateListAnimator(null);b.setBackgroundResource(R.drawable.bg_wethaq_button);b.setMinHeight(dp(62));return b;}
    private LinearLayout card(String title){LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);box.setPadding(dp(14),dp(12),dp(14),dp(14));GradientDrawable d=new GradientDrawable();d.setColor(Color.rgb(12,30,43));d.setCornerRadius(dp(18));d.setStroke(dp(1),Color.rgb(67,111,121));box.setBackground(d);TextView h=tv(title,20,gold());h.setTypeface(Typeface.DEFAULT,Typeface.BOLD);h.setGravity(Gravity.CENTER);box.addView(h,new LinearLayout.LayoutParams(-1,dp(52)));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=dp(14);box.setLayoutParams(p);return box;}
    private void base(String title){root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(14),dp(14),dp(14),dp(14));root.setBackgroundResource(R.drawable.bg_wethaq);TextView h=tv(title,22,gold());h.setGravity(Gravity.CENTER);h.setTypeface(Typeface.DEFAULT,Typeface.BOLD);root.addView(h,new LinearLayout.LayoutParams(-1,dp(68)));ScrollView sc=new ScrollView(this);content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);sc.addView(content);root.addView(sc,new LinearLayout.LayoutParams(-1,0,1));setContentView(root);}

    @Override public void onCreate(Bundle b){super.onCreate(b);prefs=getSharedPreferences("wethaq",MODE_PRIVATE);startMessageService();adminToken=prefs.getString("admin_token","");if(isOwner()){founderSession();}else if(!adminToken.isEmpty()){loadRole();}else{showAdminLogin();}}
    private void startMessageService(){try{Intent i=new Intent(this,WethaqMessageService.class);if(Build.VERSION.SDK_INT>=26)startForegroundService(i);else startService(i);}catch(Exception ignored){}}
    private boolean isOwner(){return "Hatem_Hussin_Al_Haj_Ramadan1995".equals(prefs.getString("wethaq_id",""));}

    private void founderSession(){String identityToken=prefs.getString("token","");if(identityToken.length()<10){showAdminLogin();return;}request("POST","/api/admin/founder-code",null,identityToken,r->{try{JSONObject z=new JSONObject(r);String code=z.getString("adminCode");JSONObject q=new JSONObject();q.put("name",prefs.getString("name",""));q.put("birthYear",Integer.parseInt(prefs.getString("birth_year","0")));q.put("adminCode",code);request("POST","/api/admin/login",q.toString(),null,login->{try{JSONObject a=new JSONObject(login);adminToken=a.getString("token");prefs.edit().putString("admin_token",adminToken).putString("admin_role","founder").apply();loadRole();}catch(Exception e){showAdminLogin();}});}catch(Exception e){showAdminLogin();}});}
    private void showAdminLogin(){base("🔐 الدخول إلى لوحة المنصب — وَثاق");content.addView(tv("الدخول يتم باسمك الثلاثي وسنة ميلادك ورمز المنصب السري الذي استلمته عند التعيين.",16,Color.WHITE));EditText n=field("الاسم الثلاثي"),y=field("سنة الميلاد"),c=field("الرمز السري للمنصب");y.setInputType(InputType.TYPE_CLASS_NUMBER);c.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);content.addView(n);content.addView(y);content.addView(c);Button l=btn("🔐 دخول لوحة المنصب"),back=btn("رجوع");content.addView(l);content.addView(back);l.setOnClickListener(v->adminLogin(n.getText().toString().trim(),y.getText().toString().trim(),c.getText().toString().trim()));back.setOnClickListener(v->finish());}
    private void adminLogin(String n,String y,String c){if(n.split("\\s+").length<3){toast("اكتب الاسم الثلاثي");return;}try{JSONObject q=new JSONObject();q.put("name",n);q.put("birthYear",Integer.parseInt(y));q.put("adminCode",c);request("POST","/api/admin/login",q.toString(),null,r->{try{JSONObject z=new JSONObject(r);adminToken=z.getString("token");prefs.edit().putString("admin_token",adminToken).putString("admin_role",z.optString("role")).apply();loadRole();}catch(Exception e){toast("بيانات الدخول غير صحيحة");}});}catch(Exception e){toast("سنة الميلاد غير صحيحة");}}
    private void loadRole(){request("GET","/api/admin/role",null,adminToken,r->{try{JSONObject z=new JSONObject(r);currentRole=z.optString("role","");buildCapabilities(z);showPanel(z);}catch(Exception e){prefs.edit().remove("admin_token").remove("admin_role").apply();adminToken="";if(isOwner())founderSession();else showAdminLogin();}});}
    private void buildCapabilities(JSONObject z){
        capabilities=z.optJSONObject("capabilities");
        if(capabilities!=null&&capabilities.length()>0)return;
        capabilities=new JSONObject();String role=currentRole;
        try{
            capabilities.put("manageUsers",java.util.Arrays.asList("founder","executive","deputy1","deputy2","deputy3","supervisor","admin_member").contains(role));
            capabilities.put("banPermanent",java.util.Arrays.asList("founder","executive","deputy1").contains(role));
            capabilities.put("banTemporary",java.util.Arrays.asList("founder","executive","deputy1","deputy2","deputy3","supervisor","admin_member").contains(role));
            capabilities.put("unban",java.util.Arrays.asList("founder","executive","deputy1","deputy2","deputy3","supervisor").contains(role));
            capabilities.put("warn",java.util.Arrays.asList("founder","executive","deputy1","deputy2","deputy3","supervisor","admin_member","premium").contains(role));
            capabilities.put("assign",java.util.Arrays.asList("founder","executive","deputy1","deputy2","deputy3","supervisor").contains(role));
            capabilities.put("removeRole",java.util.Arrays.asList("founder","executive","deputy1","deputy2","deputy3").contains(role));
            capabilities.put("viewStructure",java.util.Arrays.asList("founder","executive","deputy1","deputy2","deputy3","supervisor").contains(role));
            capabilities.put("viewAudit","founder".equals(role));
        }catch(Exception ignored){}
    }
    private boolean can(String key){return capabilities.optBoolean(key,false);}

    private void showPanel(JSONObject role){String label=role.optString("label",currentRole);String icon=role.optString("icon","");base(icon+" لوحة "+label+" — وَثاق");String expiry=role.optString("subscriptionExpiresAt","");String status="المنصب: "+icon+" "+label+"\nانتهاء الصلاحية: "+(expiry.isEmpty()?"بلا انتهاء":expiry);content.addView(tv(status,17,Color.WHITE));
        if(can("manageUsers"))addUserControlCard();else if(can("warn"))addWarnOnlyCard();
        if(can("assign"))addAssignmentCard(role);
        if(can("viewAudit"))addShamCashManagementCards();
        if(can("viewStructure")&&!can("viewAudit"))addStructureCard();
        if(can("viewAudit"))addAuditCards();
        Button logout=btn("🚪 خروج من لوحة المنصب");content.addView(logout);logout.setOnClickListener(v->{prefs.edit().remove("admin_token").remove("admin_role").apply();adminToken="";finish();});}

    private void addWarnOnlyCard(){
        LinearLayout box=card("⚠️ إرسال تنبيه إلى مستخدم");
        EditText id=field("معرف وَثاق للمستخدم");
        EditText message=field("نص التنبيه");message.setSingleLine(false);message.setMinHeight(dp(100));
        Button send=btn("إرسال التنبيه");box.addView(id);box.addView(message);box.addView(send);
        send.setOnClickListener(v->{
            String target=id.getText().toString().trim(),body=message.getText().toString().trim();
            if(target.isEmpty()||body.isEmpty()){toast("أدخل معرف وَثاق ونص التنبيه");return;}
            try{JSONObject q=new JSONObject().put("wethaqId",target).put("message",body);
                requestStatus("POST","/api/admin/alert",q.toString(),adminToken,(code,response)->toast(code>=200&&code<300?"تم إرسال التنبيه ✓":"تعذر إرسال التنبيه: "+error(response)));
            }catch(Exception e){toast("تعذر تجهيز التنبيه");}
        });
        content.addView(box);
    }

    private void addUserControlCard(){LinearLayout box=card("🛡 إدارة المستخدمين ضمن نطاق منصبك");targetName=field("الاسم الثلاثي للمستخدم");targetBirth=field("سنة الميلاد");targetBirth.setInputType(InputType.TYPE_CLASS_NUMBER);targetReason=field("سبب الإجراء الإداري (للحظر)");box.addView(targetName);box.addView(targetBirth);box.addView(targetReason);Button find=btn("🔎 بحث واختيار المستخدم");box.addView(find);targetStatus=tv("لم يتم اختيار مستخدم.",15,Color.WHITE);box.addView(targetStatus);
        LinearLayout row1=new LinearLayout(this);row1.setOrientation(LinearLayout.HORIZONTAL);Button temp=btn("حظر مؤقت"),permanent=btn("حظر دائم");temp.setEnabled(can("banTemporary"));permanent.setEnabled(can("banPermanent"));row1.addView(temp,new LinearLayout.LayoutParams(0,dp(64),1));row1.addView(permanent,new LinearLayout.LayoutParams(0,dp(64),1));box.addView(row1);
        LinearLayout row2=new LinearLayout(this);row2.setOrientation(LinearLayout.HORIZONTAL);Button warn=btn("تنبيه"),unban=btn("إزالة حظر");warn.setEnabled(can("warn"));unban.setEnabled(can("unban"));row2.addView(warn,new LinearLayout.LayoutParams(0,dp(64),1));row2.addView(unban,new LinearLayout.LayoutParams(0,dp(64),1));box.addView(row2);
        if(can("removeRole")){Button remove=btn("🗑 إزالة المنصب الإداري");box.addView(remove);remove.setOnClickListener(v->removeTargetRole());}
        find.setOnClickListener(v->findTarget());temp.setOnClickListener(v->temporaryBanDialog());permanent.setOnClickListener(v->banTarget(0));warn.setOnClickListener(v->warnTarget());unban.setOnClickListener(v->unbanTarget());content.addView(box);}
    private void findTarget(){
        String q=targetName.getText().toString().trim();
        if(q.length()<2){toast("أدخل الاسم للبحث");return;}
        requestStatus("GET","/api/admin/users?q="+enc(q),null,adminToken,(code,raw)->{
            if(code<200||code>=300){toast("تعذر البحث: "+error(raw));return;}
            try{
                JSONArray users=new JSONObject(raw).optJSONArray("users");
                if(users==null||users.length()==0){selectedUserId="";targetStatus.setText("لم يتم العثور على مستخدم.");return;}
                final ArrayList<JSONObject> candidates=new ArrayList<>();ArrayList<String> labels=new ArrayList<>();
                for(int i=0;i<users.length();i++){JSONObject u=users.optJSONObject(i);if(u==null)continue;candidates.add(u);labels.add(u.optString("name","مستخدم")+" — "+u.optString("wethaq_id","")+" — "+u.optString("birth_year",""));}
                if(candidates.isEmpty()){selectedUserId="";targetStatus.setText("لم يتم العثور على مستخدم.");return;}
                new AlertDialog.Builder(this).setTitle("اختر الحساب المقصود").setItems(labels.toArray(new String[0]),(d,which)->{
                    JSONObject u=candidates.get(which);selectedUserId=u.optString("wethaq_id");
                    targetName.setText(u.optString("name"));targetBirth.setText(u.optString("birth_year"));
                    JSONObject ban=u.optJSONObject("ban");
                    targetStatus.setText("👤 "+u.optString("name")+"\nمعرف وَثاق: "+selectedUserId+"\nسنة الميلاد: "+u.optString("birth_year")+"\nالمنصب الحالي: "+localRole(u.optString("admin_role","user"))+"\nالحالة: "+(ban==null?"نشط":"محظور")+(ban==null?"":"\nسبب الحظر: "+ban.optString("reason","غير محدد")));
                }).setNegativeButton("إلغاء",null).show();
            }catch(Exception e){toast("تعذر قراءة نتائج البحث");}
        });
    }
    private void temporaryBanDialog(){if(!can("banTemporary")){toast("هذا الإجراء غير متاح لمنصبك");return;}final EditText m=field("مدة الحظر بالدقائق");m.setInputType(InputType.TYPE_CLASS_NUMBER);new AlertDialog.Builder(this).setTitle("حظر مؤقت").setView(m).setPositiveButton("تنفيذ",(d,w)->{try{int minutes=Integer.parseInt(m.getText().toString().trim());if(minutes<=0)throw new NumberFormatException();banTarget(minutes);}catch(Exception e){toast("أدخل مدة صحيحة أكبر من صفر");}}).setNegativeButton("إلغاء",null).show();}
    private void banTarget(int minutes){if(selectedUserId.isEmpty()){toast("اختر المستخدم أولًا");return;}if(minutes==0&&!can("banPermanent")){toast("الحظر الدائم غير متاح لمنصبك");return;}if(minutes>0&&!can("banTemporary")){toast("الحظر المؤقت غير متاح لمنصبك");return;}try{JSONObject q=new JSONObject();q.put("wethaqId",selectedUserId);q.put("minutes",minutes);q.put("reason",targetReason==null||targetReason.getText().toString().trim().isEmpty()?(minutes>0?"حظر مؤقت بقرار إداري":"حظر دائم بقرار إداري"):targetReason.getText().toString().trim());request("POST","/api/admin/rbac/ban",q.toString(),adminToken,r->{targetStatus.setText("🚫 تم تنفيذ الحظر على "+selectedUserId+(minutes>0?"\nالمدة: "+minutes+" دقيقة":"\nحظر دائم"));toast("تم تنفيذ الحظر ✓");});}catch(Exception e){toast("فشل الحظر");}}
    private void unbanTarget(){if(!can("unban")){toast("إزالة الحظر غير متاحة لمنصبك");return;}if(selectedUserId.isEmpty()){toast("اختر المستخدم أولًا");return;}try{JSONObject q=new JSONObject();q.put("wethaqId",selectedUserId);requestStatus("POST","/api/admin/unban",q.toString(),adminToken,(code,body)->{if(code>=200&&code<300){try{JSONObject o=new JSONObject(body);int removed=o.optInt("removed",1);targetStatus.setText(removed>0?"✅ تمت إزالة الحظر عن "+selectedUserId:"ℹ️ المستخدم غير محظور حاليًا: "+selectedUserId);toast(removed>0?"تمت إزالة الحظر ✓":"لا يوجد حظر لإزالته");}catch(Exception ignored){targetStatus.setText("✅ تمت إزالة الحظر عن "+selectedUserId);toast("تمت إزالة الحظر ✓");}}else{String msg=error(body);targetStatus.setText("❌ فشل إزالة الحظر: "+msg);toast("فشل إزالة الحظر: "+msg);}});}catch(Exception e){toast("فشل إزالة الحظر");}}
    private void warnTarget(){if(!can("warn")){toast("التنبيه غير متاح لمنصبك");return;}if(selectedUserId.isEmpty()){toast("اختر المستخدم أولًا");return;}final EditText msg=field("رسالة التنبيه");new AlertDialog.Builder(this).setTitle("تنبيه المستخدم").setView(msg).setPositiveButton("إرسال",(d,w)->{String message=msg.getText().toString().trim();if(message.isEmpty()){toast("اكتب رسالة التنبيه");return;}try{JSONObject q=new JSONObject();q.put("wethaqId",selectedUserId);q.put("message",message);request("POST","/api/admin/alert",q.toString(),adminToken,r->toast("تم إرسال التنبيه ✓"));}catch(Exception e){toast("فشل التنبيه");}}).setNegativeButton("إلغاء",null).show();}
    private void removeTargetRole(){if(!can("removeRole")){toast("إزالة المنصب غير متاحة لمنصبك");return;}if(selectedUserId.isEmpty()){toast("اختر صاحب المنصب أولًا");return;}new AlertDialog.Builder(this).setTitle("إزالة المنصب").setMessage("سيتم إنهاء المنصب الإداري للمستخدم المحدد. هل تريد المتابعة؟").setPositiveButton("إزالة",(d,w)->{try{JSONObject q=new JSONObject();q.put("wethaqId",selectedUserId);request("POST","/api/admin/remove-role",q.toString(),adminToken,r->{targetStatus.setText("✅ تمت إزالة المنصب");toast("تمت إزالة المنصب ✓");});}catch(Exception e){toast("فشل إزالة المنصب");}}).setNegativeButton("إلغاء",null).show();}

    private void addAssignmentCard(JSONObject role){LinearLayout box=card("📋 التعيين الإداري — حسب صلاحية منصبك");EditText name=field("الاسم الثلاثي للمستخدم");EditText birth=field("سنة الميلاد");EditText personal=field("الرقم الشخصي (6-12 أرقام)");birth.setInputType(InputType.TYPE_CLASS_NUMBER);personal.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD);box.addView(name);box.addView(birth);box.addView(personal);Button verify=btn("🔎 تحقق أولي من المستخدم");box.addView(verify);TextView selected=tv("لم يتم اختيار مستخدم للتعيين.",15,Color.WHITE);box.addView(selected);
        Spinner sp=new Spinner(this);java.util.ArrayList<String> labels=new java.util.ArrayList<>(),keys=new java.util.ArrayList<>();labels.add("اختر المنصب");keys.add("");JSONArray allowed=role.optJSONArray("appoints");String[][] all={{"executive","🏛 المدير التنفيذي"},{"deputy1","🥇 النائب الأول"},{"deputy2","🥈 النائب الثاني"},{"deputy3","🥉 النائب الثالث"},{"supervisor","🛡 المشرف"},{"admin_member","👥 عضو الإدارة"},{"premium","⭐ عضو مميز"}};for(String[] x:all){if(allowed!=null&&allowed.toString().contains("\""+x[0]+"\"")){keys.add(x[0]);labels.add(x[1]);}}ArrayAdapter<String> adapter=new ArrayAdapter<String>(this,android.R.layout.simple_spinner_item,labels){public android.view.View getView(int p,android.view.View v,android.view.ViewGroup g){TextView t=(TextView)super.getView(p,v,g);t.setTextColor(Color.WHITE);t.setGravity(Gravity.END);return t;}public android.view.View getDropDownView(int p,android.view.View v,android.view.ViewGroup g){TextView t=(TextView)super.getDropDownView(p,v,g);t.setTextColor(Color.WHITE);t.setBackgroundColor(Color.DKGRAY);return t;}};sp.setAdapter(adapter);box.addView(sp,new LinearLayout.LayoutParams(-1,dp(62)));sp.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onItemSelected(android.widget.AdapterView<?> p,android.view.View v,int pos,long id){selectedRole=keys.get(pos);}public void onNothingSelected(android.widget.AdapterView<?> p){selectedRole="";}});
        Button confirm=btn("📌 تثبيت التعيين");box.addView(confirm);TextView result=tv("الرقم الشخصي يُرسل إلى الخادم للتحقق فقط ولا يُعرض في السجل. بعد نجاح التعيين سيظهر زر لنسخ رمز المنصب السري.",15,Color.WHITE);box.addView(result);
        verify.setOnClickListener(v->findAssignmentUser(name,birth,personal,selected));confirm.setOnClickListener(v->assign(name,birth,personal,result));content.addView(box);}
    private void findAssignmentUser(EditText n,EditText b,EditText p,TextView result){
        String q=n.getText().toString().trim();selectedAssignmentId="";
        if(q.length()<2){toast("أدخل الاسم للبحث");return;}
        requestStatus("GET","/api/admin/users?q="+enc(q),null,adminToken,(code,raw)->{
            if(code<200||code>=300){result.setText("تعذر البحث: "+error(raw));return;}
            try{
                JSONArray users=new JSONObject(raw).optJSONArray("users");
                if(users==null||users.length()==0){result.setText("لم يتم العثور على مستخدم.");return;}
                final ArrayList<JSONObject> candidates=new ArrayList<>();ArrayList<String> labels=new ArrayList<>();
                for(int i=0;i<users.length();i++){JSONObject u=users.optJSONObject(i);if(u==null)continue;candidates.add(u);labels.add(u.optString("name","مستخدم")+" — "+u.optString("wethaq_id","")+" — "+u.optString("birth_year",""));}
                if(candidates.isEmpty()){result.setText("لم يتم العثور على مستخدم.");return;}
                new AlertDialog.Builder(this).setTitle("حدد المستخدم الذي سيُعيّن").setItems(labels.toArray(new String[0]),(d,which)->{
                    JSONObject u=candidates.get(which);selectedAssignmentId=u.optString("wethaq_id");
                    n.setText(u.optString("name"));b.setText(u.optString("birth_year"));
                    result.setText("✅ تم اختيار: "+u.optString("name")+"\nمعرف وَثاق: "+selectedAssignmentId+"\nيُتحقق من الرقم الشخصي على الخادم عند التثبيت.");
                }).setNegativeButton("إلغاء",null).show();
            }catch(Exception e){result.setText("تعذر قراءة نتائج البحث");}
        });
    }
    private void assign(EditText n,EditText b,EditText p,TextView result){if(!can("assign")){toast("التعيين غير متاح لمنصبك");return;}if(selectedAssignmentId.isEmpty()||selectedRole.isEmpty()){toast("تحقق من المستخدم واختر المنصب");return;}String code=p.getText().toString().trim();if(!code.matches("\\d{6,12}")){toast("الرقم الشخصي يجب أن يكون 6-12 أرقام");return;}try{JSONObject q=new JSONObject();q.put("wethaqId",selectedAssignmentId);q.put("name",n.getText().toString().trim());q.put("birthYear",Integer.parseInt(b.getText().toString().trim()));q.put("personalCode",code);q.put("role",selectedRole);requestStatus("POST","/api/admin/assign",q.toString(),adminToken,(status,response)->{
 if(status==402){result.setText("💳 هذا المنصب يتطلب اشتراكًا مدفوعًا عبر شام كاش. يجب على صاحب الحساب فتح وَثاق من هويته الشخصية، ثم الدخول إلى الاشتراك والدفع وإرسال رقم العملية للمؤسس للمراجعة.");toast("لا يمكن تثبيت المنصب قبل اعتماد الدفع عبر شام كاش.");return;}
 if(status<200||status>=300){String message=error(response);result.setText("❌ تعذر التعيين: "+message);toast("فشل التعيين: "+message);return;}
 try{JSONObject z=new JSONObject(response);String adminCode=z.optString("adminCode");JSONObject u=z.optJSONObject("user");result.setText("✅ تم تثبيت التعيين رسميًا\\n👤 "+(u==null?"":u.optString("name"))+"\\n🎖 "+localRole(z.optString("role"))+"\\n🔐 تم إنشاء رمز المنصب السري — استخدم زر النسخ أدناه.");showAdminCodeDialog(adminCode);}
 catch(Exception e){toast("فشل قراءة نتيجة التعيين");}
});}catch(Exception e){toast("بيانات التعيين غير صحيحة");}}
    private void showAdminCodeDialog(String code){if(code==null||code.isEmpty()){toast("لم يصل رمز المنصب");return;}LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);box.setPadding(dp(10),dp(4),dp(10),dp(4));TextView info=tv("رمز المنصب السري\nاحتفظ به ولا تشاركه إلا مع صاحب المنصب.",16,Color.WHITE);info.setGravity(Gravity.CENTER);TextView codeView=tv(code,20,gold());codeView.setGravity(Gravity.CENTER);codeView.setTextIsSelectable(true);box.addView(info);box.addView(codeView,new LinearLayout.LayoutParams(-1,dp(76)));new AlertDialog.Builder(this).setTitle("✅ تم إنشاء رمز المنصب").setView(box).setPositiveButton("📋 نسخ الرمز",(d,w)->copyText("رمز المنصب",code)).setNegativeButton("إغلاق",null).show();}
    private void copyText(String label,String value){try{ClipboardManager cm=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);cm.setPrimaryClip(ClipData.newPlainText(label,value));toast("تم نسخ "+label+" ✓");}catch(Exception e){toast("تعذر نسخ الرمز");}}

    private void addStructureCard(){Button structure=btn("📊 عرض الهيكل الإداري");content.addView(structure);structure.setOnClickListener(v->historyPublic());}
    private void addAuditCards(){
        Button login=btn("👤 سجل دخول المستخدمين"),pos=btn("🏛 سجل المناصب والتعيينات"),structure=btn("📊 الهيكل الإداري العام"),audit=btn("🧾 سجل تدقيق المؤسس"),complaints=btn("📨 صندوق شكاوى المؤسس");
        content.addView(login);content.addView(pos);content.addView(structure);content.addView(audit);content.addView(complaints);
        TextView hint=tv("اضغط مطولًا على أي سجل لإزالته بعد التأكيد. الشكاوى محفوظة في صندوق مستقل.",13,Color.rgb(190,204,214));content.addView(hint);
        login.setOnClickListener(v->history("/api/admin/login-history?limit=200","سجل دخول المستخدمين"));
        pos.setOnClickListener(v->history("/api/admin/position-history?limit=200","سجل المناصب والتعيينات"));
        structure.setOnClickListener(v->historyPublic());
        audit.setOnClickListener(v->history("/api/admin/audit-log","سجل تدقيق المؤسس"));
        complaints.setOnClickListener(v->history("/api/admin/complaints","صندوق شكاوى المؤسس"));
        requestStatus("GET","/api/admin/complaints",null,adminToken,(code,body)->{
            if(code>=200&&code<300)try{JSONObject box=new JSONObject(body);int open=box.optInt("open_count",0);complaints.setText("📨 صندوق شكاوى المؤسس · "+open+" جديدة");}catch(Exception ignored){}
        });
    }
    private void history(String path,String title){request("GET",path,null,adminToken,r->{if(path.startsWith("/api/admin/complaints"))showComplaintsInbox(title,r);else showHistoryList(title,r,path);});}
    private void showHistoryList(String title,String raw,String path){
        JSONObject data;JSONArray records;
        try{data=new JSONObject(raw);records=path.contains("/audit-log")?data.optJSONArray("logs"):data.optJSONArray("entries");}
        catch(Exception e){toast("تعذر قراءة السجلات");return;}
        base(title);
        TextView hint=tv("اضغط على البطاقة لعرض تفاصيلها، أو اضغط مطولًا لحذف سجل محدد بعد التأكيد.",13,Color.rgb(190,204,214));content.addView(hint);
        Button back=btn("رجوع إلى لوحة المؤسس");content.addView(back);back.setOnClickListener(v->loadRole());
        LinearLayout list=new LinearLayout(this);list.setOrientation(LinearLayout.VERTICAL);content.addView(list);
        if(records==null||records.length()==0){list.addView(tv("لا توجد سجلات لعرضها.",16,Color.LTGRAY));return;}
        for(int i=0;i<records.length();i++){
            JSONObject item=records.optJSONObject(i);if(item==null)continue;
            long id=item.optLong("id",0);if(id<1)continue;
            String details=historyRecordText(item,path);
            String heading=path.contains("login-history")?"👤 سجل دخول":path.contains("position-history")?"🏛 سجل منصب":"🧾 سجل تدقيق";
            LinearLayout row=card(heading+" · #"+id);
            TextView text=tv(details,15,Color.WHITE);row.addView(text,new LinearLayout.LayoutParams(-1,-2));
            Button delete=btn("🗑 حذف هذا السجل");row.addView(delete);
            delete.setOnClickListener(v->confirmDeleteHistoryRecord(path,title,id,details));
            list.addView(row);
            row.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("تفاصيل السجل").setMessage(details).setPositiveButton("إغلاق",null).show());
            row.setOnLongClickListener(v->{v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);confirmDeleteHistoryRecord(path,title,id,details);return true;});
        }
    }
    private String historyRecordText(JSONObject e,String path){
        StringBuilder out=new StringBuilder();
        if(path.contains("login-history")){
            out.append("📅 التاريخ: ").append(e.optString("created_at","غير متوفر"));
            out.append("\\n👤 الاسم: ").append(e.optString("name","غير متوفر"));
            out.append("\\n🆔 معرف وَثاق: ").append(e.optString("wethaq_id","غير متوفر"));
            out.append("\\n🔐 العملية: ").append(localLoginType(e.optString("login_type")));
        }else if(path.contains("position-history")){
            out.append("📅 تاريخ التولي: ").append(e.optString("appointed_at","غير متوفر"));
            out.append("\\n👤 الاسم: ").append(e.optString("name","غير متوفر"));
            out.append("\\n🆔 معرف وَثاق: ").append(e.optString("wethaq_id","غير متوفر"));
            out.append("\\n🎖 المنصب: ").append(e.optString("icon","")).append(' ').append(e.optString("role_label",localRole(e.optString("role"))));
            out.append("\\n👑 عيّنه: ").append(e.optString("appointed_by_name","غير متوفر"));
            out.append("\\n⏳ انتهاء الصلاحية: ").append(e.optString("expires_at","غير محدد"));
            out.append("\\n🏁 تاريخ الانتهاء: ").append(e.optString("ended_at","ما زال قائمًا"));
        }else{
            out.append("📅 التاريخ: ").append(e.optString("created_at","غير متوفر"));
            out.append("\\n⚙️ العملية: ").append(localAction(e.optString("action")));
            out.append("\\n🎖 المنصب: ").append(localRole(e.optString("role")));
            out.append("\\n👤 المنفذ: ").append(e.optString("actor_name","غير متوفر"));
            String target=e.optString("target_name","");if(!target.isEmpty())out.append("\\n🎯 المستهدف: ").append(target);
            String details=e.optString("details","");if(!details.isEmpty())out.append("\\n📝 التفاصيل: ").append(details);
        }
        return out.toString();
    }
    private void confirmDeleteHistoryRecord(String path,String title,long id,String details){
        int queryIndex=path.indexOf('?');String endpoint=(queryIndex>=0?path.substring(0,queryIndex):path)+"/"+id;
        new AlertDialog.Builder(this).setTitle("تأكيد حذف السجل")
            .setMessage("سيُحذف هذا السجل نهائيًا، وستُسجل عملية الحذف نفسها في سجل تدقيق جديد.\n\n"+details+"\n\nهل تريد المتابعة؟")
            .setPositiveButton("حذف السجل",(d,w)->requestStatus("DELETE",endpoint,null,adminToken,(code,body)->{
                if(code>=200&&code<300){toast("تم حذف السجل ✓");history(path,title);}
                else{
                    String reason=error(body);
                    if(code==404&&(body==null||body.contains("Cannot DELETE")||reason.contains("Cannot DELETE"))){
                        toast("مسار حذف السجلات غير متاح على الخادم المنشور بعد. يلزم نشر تحديث الخادم أولًا.");
                    }else toast("تعذر حذف السجل (رمز "+code+"): "+reason);
                }
            })).setNegativeButton("إلغاء",null).show();
    }
    private void showComplaintsInbox(String title,String raw){
        JSONObject data;JSONArray complaints;
        try{data=new JSONObject(raw);complaints=data.optJSONArray("complaints");}
        catch(Exception e){toast("تعذر قراءة صندوق الشكاوى");return;}
        base(title);
        TextView summary=tv("الشكاوى الجديدة: "+(data.optInt("open_count",0))+" · جميع الشكاوى محفوظة هنا بعيدًا عن جهات الاتصال.",15,gold());content.addView(summary);
        TextView hint=tv("اضغط على الشكوى لقراءتها وإدارة حالتها، أو اضغط مطولًا لفتح الإجراءات.",13,Color.rgb(190,204,214));content.addView(hint);
        Button back=btn("رجوع إلى لوحة المؤسس");content.addView(back);back.setOnClickListener(v->loadRole());
        LinearLayout list=new LinearLayout(this);list.setOrientation(LinearLayout.VERTICAL);content.addView(list);
        if(complaints==null||complaints.length()==0){list.addView(tv("صندوق الشكاوى فارغ حاليًا ✓",17,Color.LTGRAY));return;}
        for(int i=0;i<complaints.length();i++){
            JSONObject item=complaints.optJSONObject(i);if(item==null)continue;
            long id=item.optLong("id",0);if(id<1)continue;
            String status=item.optString("status","open");
            String state="resolved".equals(status)?"✅ تمت المعالجة":"🆕 جديدة";
            LinearLayout row=card(state+" · شكوى #"+id);
            TextView sender=tv(item.optString("from_name","مستخدم")+" · "+item.optString("from_wethaq_id",""),14,Color.rgb(210,205,185));
            TextView body=tv(item.optString("message",""),16,Color.WHITE);
            TextView date=tv("📅 "+item.optString("created_at","غير متوفر"),12,Color.LTGRAY);
            row.addView(sender);row.addView(body);row.addView(date);list.addView(row);
            row.setOnClickListener(v->showComplaintActions(item));
            row.setOnLongClickListener(v->{v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);showComplaintActions(item);return true;});
        }
    }
    private void showComplaintActions(JSONObject complaint){
        long id=complaint.optLong("id",0);if(id<1)return;
        String status=complaint.optString("status","open");
        String next="resolved".equals(status)?"open":"resolved";
        String action="resolved".equals(status)?"إعادة فتح الشكوى":"تمييز الشكوى بأنها عولجت";
        String message="من: "+complaint.optString("from_name","مستخدم")+"\nمعرف وَثاق: "+complaint.optString("from_wethaq_id","")+"\nالتاريخ: "+complaint.optString("created_at","غير متوفر")+"\nالحالة: "+("resolved".equals(status)?"تمت المعالجة":"جديدة")+"\n\n"+complaint.optString("message","");
        new AlertDialog.Builder(this).setTitle("شكوى رقم "+id).setMessage(message)
            .setPositiveButton(action,(d,w)->requestStatus("POST","/api/admin/complaints/"+id+"/status",complaintStatusBody(next),adminToken,(code,body)->{
                if(code>=200&&code<300){toast("تم تحديث حالة الشكوى ✓");history("/api/admin/complaints","صندوق شكاوى المؤسس");}else toast("تعذر تحديث الشكوى: "+error(body));
            }))
            .setNeutralButton("حذف الشكوى",(d,w)->confirmDeleteComplaint(id,complaint.optString("from_name","مستخدم")))
            .setNegativeButton("إغلاق",null).show();
    }
    private String complaintStatusBody(String status){try{return new JSONObject().put("status",status).toString();}catch(Exception e){return "{}";}}
    private void confirmDeleteComplaint(long id,String sender){
        new AlertDialog.Builder(this).setTitle("تأكيد حذف الشكوى").setMessage("سيتم حذف الشكوى المقدمة من "+sender+" نهائيًا من صندوق المؤسس. هل تريد المتابعة؟")
            .setPositiveButton("حذف نهائي",(d,w)->requestStatus("DELETE","/api/admin/complaints/"+id,null,adminToken,(code,body)->{
                if(code>=200&&code<300){toast("تم حذف الشكوى ✓");history("/api/admin/complaints","صندوق شكاوى المؤسس");}else toast("تعذر حذف الشكوى: "+error(body));
            })).setNegativeButton("إلغاء",null).show();
    }

    private void addShamCashManagementCards(){
        LinearLayout box=card("💳 إدارة اشتراكات شام كاش");
        Button prices=btn("تحديد أسعار المناصب بالليرة السورية"),orders=btn("طلبات الدفع والتحويلات الواردة");
        box.addView(prices);box.addView(orders);content.addView(box);
        prices.setOnClickListener(v->showShamCashPlans());orders.setOnClickListener(v->showShamCashOrders());
    }
    private void showShamCashPlans(){
        requestStatus("GET","/api/admin/shamcash/plans",null,adminToken,(code,raw)->{
            if(code<200||code>=300){toast("تعذر تحميل الأسعار: "+error(raw));return;}
            try{
                JSONArray plans=new JSONObject(raw).optJSONArray("plans");
                if(plans==null||plans.length()==0){toast("لا توجد خطط اشتراك.");return;}
                LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);form.setPadding(dp(12),dp(6),dp(12),dp(6));
                ArrayList<EditText> amounts=new ArrayList<>();ArrayList<String> roles=new ArrayList<>();
                for(int i=0;i<plans.length();i++){
                    JSONObject p=plans.optJSONObject(i);if(p==null)continue;String role=p.optString("role","");
                    roles.add(role);form.addView(tv(p.optString("label",role),17,Color.WHITE));
                    EditText price=field("السعر بالليرة السورية — صفر لتعطيل المنصب");price.setInputType(InputType.TYPE_CLASS_NUMBER);
                    price.setText(String.valueOf(p.optLong("priceSyp",0)));amounts.add(price);form.addView(price);
                }
                ScrollView scroll=new ScrollView(this);scroll.addView(form);
                new AlertDialog.Builder(this).setTitle("أسعار الاشتراكات السنوية · ل.س").setView(scroll)
                    .setPositiveButton("حفظ الأسعار",(d,w)->{
                        try{
                            JSONArray updated=new JSONArray();
                            for(int i=0;i<roles.size();i++){
                                String value=amounts.get(i).getText().toString().trim();long amount=Long.parseLong(value.isEmpty()?"0":value);
                                updated.put(new JSONObject().put("role",roles.get(i)).put("priceSyp",amount));
                            }
                            requestStatus("POST","/api/admin/shamcash/plans",new JSONObject().put("plans",updated).toString(),adminToken,(c,b)->toast(c>=200&&c<300?"تم حفظ أسعار الاشتراكات ✓":"تعذر حفظ الأسعار: "+error(b)));
                        }catch(Exception e){toast("أدخل مبالغ صحيحة بالأرقام");}
                    }).setNegativeButton("إلغاء",null).show();
            }catch(Exception e){toast("تعذر قراءة أسعار الاشتراكات");}
        });
    }
    private void showShamCashOrders(){
        requestStatus("GET","/api/admin/shamcash/orders",null,adminToken,(code,raw)->{
            if(code<200||code>=300){toast("تعذر تحميل طلبات الدفع: "+error(raw));return;}
            try{
                JSONArray orders=new JSONObject(raw).optJSONArray("orders");
                base("طلبات الدفع عبر شام كاش");
                Button back=btn("رجوع إلى لوحة المؤسس");content.addView(back);back.setOnClickListener(v->loadRole());
                LinearLayout list=new LinearLayout(this);list.setOrientation(LinearLayout.VERTICAL);content.addView(list);
                if(orders==null||orders.length()==0){list.addView(tv("لا توجد طلبات تحويل قيد المراجعة.",16,Color.LTGRAY));return;}
                for(int i=0;i<orders.length();i++){
                    JSONObject order=orders.optJSONObject(i);if(order==null)continue;
                    String state=order.optString("status","");
                    LinearLayout row=card("submitted".equals(state)?"🟡 طلب تحويل بانتظار المطابقة":"paid".equals(state)?"✅ دفعة معتمدة":"طلب مرفوض");
                    row.addView(tv(order.optString("userName","مستخدم")+" · "+localRole(order.optString("role","")),16,Color.WHITE));
                    row.addView(tv(order.optString("amountSyp","0")+" ل.س",17,gold()));
                    row.addView(tv("رقم الطلب: "+order.optString("id","")+" · الحالة: "+state,13,Color.LTGRAY));
                    list.addView(row);row.setOnClickListener(v->showShamCashOrderDetails(order));
                }
            }catch(Exception e){toast("تعذر قراءة طلبات الدفع");}
        });
    }
    private void showShamCashOrderDetails(JSONObject order){
        long id=order.optLong("id",0);if(id<1)return;
        String detail="صاحب الطلب: "+order.optString("userName","مستخدم")
            +"\nمعرف الحساب: "+order.optString("userWethaqId","")
            +"\nالمنصب: "+localRole(order.optString("role",""))
            +"\nالمبلغ: "+order.optString("amountSyp","0")+" ل.س"
            +"\nملاحظة التحويل: "+order.optString("paymentNote","")
            +"\nرقم العملية: "+order.optString("transactionId","")
            +"\nوقت الإرسال: "+order.optString("submittedAt","")
            +"\n\nافتح تطبيق شام كاش وتحقق يدويًا من وصول التحويل إلى عنوان الاستقبال، ومن تطابق المبلغ وملاحظة التحويل ورقم العملية قبل الاعتماد. لا تعتمد على صورة شاشة فقط.";
        if(!"submitted".equals(order.optString("status",""))){new AlertDialog.Builder(this).setTitle("تفاصيل طلب الدفع #"+id).setMessage(detail).setPositiveButton("إغلاق",null).show();return;}
        new AlertDialog.Builder(this).setTitle("مراجعة طلب الدفع #"+id).setMessage(detail)
            .setPositiveButton("مطابقة واعتماد",(d,w)->new AlertDialog.Builder(this)
                .setTitle("تأكيد اعتماد التحويل")
                .setMessage("هل تحققت بنفسك من التحويل في شام كاش؟ سيؤدي الاعتماد إلى تفعيل الاشتراك لمدة سنة.")
                .setPositiveButton("اعتماد",(x,y)->decideShamCashOrder(id,"approve",""))
                .setNegativeButton("إلغاء",null).show())
            .setNeutralButton("رفض الطلب",(d,w)->{
                EditText reason=field("سبب الرفض");
                new AlertDialog.Builder(this).setTitle("رفض طلب الدفع").setView(reason)
                    .setPositiveButton("تأكيد الرفض",(x,y)->decideShamCashOrder(id,"reject",reason.getText().toString().trim()))
                    .setNegativeButton("إلغاء",null).show();
            }).setNegativeButton("إغلاق",null).show();
    }
    private void decideShamCashOrder(long id,String decision,String reason){
        try{
            JSONObject body=new JSONObject().put("decision",decision).put("reason",reason==null?"":reason);
            requestStatus("POST","/api/admin/shamcash/orders/"+id+"/decision",body.toString(),adminToken,(code,raw)->{
                if(code>=200&&code<300){toast("تم "+("approve".equals(decision)?"اعتماد":"رفض")+" الطلب ✓");showShamCashOrders();}
                else toast("تعذر إكمال الإجراء: "+error(raw));
            });
        }catch(Exception e){toast("تعذر تجهيز قرار الدفع");}
    }

    private void historyPublic(){request("GET","/api/admin/structure",null,adminToken,r->showText("الهيكل الإداري",r));}
    private String localRole(String role){if(role==null)return "غير محدد";switch(role){case "founder":return "👑 المؤسس";case "executive":return "🏛 المدير التنفيذي";case "deputy1":return "🥇 النائب الأول";case "deputy2":return "🥈 النائب الثاني";case "deputy3":return "🥉 النائب الثالث";case "supervisor":return "🛡 المشرف";case "admin_member":return "👥 عضو الإدارة";case "premium":return "⭐ عضو مميز";case "user":return "👤 مستخدم";default:return role;}}
    private String localLoginType(String type){if(type==null)return "غير محدد";switch(type){case "identity":return "إنشاء هوية";case "personal":return "تسجيل دخول";case "admin":return "دخول إداري";default:return type;}}
    private String localAction(String action){if(action==null)return "غير محدد";switch(action){case "assign":return "تعيين منصب";case "remove_role":return "إزالة منصب";case "ban":return "حظر";case "alert":return "تنبيه إداري";case "founder_code_issued":return "إصدار رمز المؤسس";default:return action;}}
    private String formatRecords(String raw){try{JSONObject z=new JSONObject(raw);StringBuilder out=new StringBuilder();JSONArray entries=z.optJSONArray("entries");if(entries!=null){for(int i=0;i<entries.length();i++){JSONObject e=entries.getJSONObject(i);if(i>0)out.append("\n────────────────────\n");out.append("📅 التاريخ: ").append(e.optString("created_at","غير متوفر"));out.append("\n👤 الاسم: ").append(e.optString("name","غير متوفر"));out.append("\n🆔 معرف وَثاق: ").append(e.optString("wethaq_id","غير متوفر"));if(e.has("login_type"))out.append("\n🔐 العملية: ").append(localLoginType(e.optString("login_type")));if(e.has("role"))out.append("\n🎖 المنصب: ").append(e.optString("icon","")).append(' ').append(e.optString("role_label",localRole(e.optString("role"))));}}
        JSONArray logs=z.optJSONArray("logs");if(logs!=null){for(int i=0;i<logs.length();i++){JSONObject e=logs.getJSONObject(i);if(i>0)out.append("\n────────────────────\n");out.append("📅 التاريخ: ").append(e.optString("created_at","غير متوفر"));out.append("\n⚙️ العملية: ").append(localAction(e.optString("action")));out.append("\n🎖 المنصب: ").append(localRole(e.optString("role")));out.append("\n👤 المنفذ: ").append(e.optString("actor_name","غير متوفر"));String target=e.optString("target_name","");if(!target.isEmpty())out.append("\n🎯 المستهدف: ").append(target);String details=e.optString("details","");if(!details.isEmpty())out.append("\n📝 التفاصيل: ").append(details);}}
        JSONArray roles=z.optJSONArray("roles");if(roles!=null){for(int i=0;i<roles.length();i++){JSONObject role=roles.getJSONObject(i);if(i>0)out.append("\n────────────────────\n");out.append(role.optString("icon","👤")).append(' ').append(role.optString("label",localRole(role.optString("role"))));out.append("\n📊 الإشغال: ").append(role.optInt("activeCount",0));int cap=role.optInt("capacity",-1);if(cap>=0)out.append('/').append(cap);JSONArray members=role.optJSONArray("members");if(members!=null&&members.length()>0){for(int j=0;j<members.length();j++){JSONObject m=members.getJSONObject(j);out.append("\n  👤 ").append(m.optString("name","غير متوفر"));out.append(" — 🆔 ").append(m.optString("wethaq_id","غير متوفر"));String appointed=m.optString("appointedAt","");if(!appointed.isEmpty())out.append("\n  📅 تاريخ التولي: ").append(appointed);}}else out.append("\nلا يوجد شاغل حاليًا.");}}
        if(out.length()==0)out.append("لا توجد سجلات لعرضها.");return out.toString();}catch(Exception e){return "تعذر قراءة السجل بالعربية: "+e.getMessage();}}
    private void showText(String title,String raw){new AlertDialog.Builder(this).setTitle(title).setMessage(formatRecords(raw)).setPositiveButton("إغلاق",null).show();}

    private String enc(String s){try{return URLEncoder.encode(s,"UTF-8");}catch(Exception e){return "";}}
    private interface CB{void ok(String s);}
    private interface SCB{void done(int code,String body);}
    private void request(String method,String path,String body,String token,CB cb){new Thread(()->{try{HttpURLConnection c=(HttpURLConnection)new URL(API+path).openConnection();c.setRequestMethod(method);c.setConnectTimeout(12000);c.setReadTimeout(20000);c.setUseCaches(false);c.setRequestProperty("Accept","application/json");if(token!=null&&!token.isEmpty())c.setRequestProperty("Authorization","Bearer "+token);if(body!=null){c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json; charset=UTF-8");try(OutputStream o=c.getOutputStream()){o.write(body.getBytes(StandardCharsets.UTF_8));}}int code=c.getResponseCode();InputStream in=code<400?c.getInputStream():c.getErrorStream();ByteArrayOutputStream out=new ByteArrayOutputStream();if(in!=null){byte[] b= new byte[4096];int n;while((n=in.read(b))!=-1)out.write(b,0,n);in.close();}String s=new String(out.toByteArray(),StandardCharsets.UTF_8);runOnUiThread(()->{if(code>=200&&code<300)cb.ok(s);else toast("فشل: "+error(s));});}catch(Exception e){runOnUiThread(()->toast("تعذر الاتصال بالخادم"));}}).start();}
    private void requestStatus(String method,String path,String body,String token,SCB cb){new Thread(()->{try{HttpURLConnection c=(HttpURLConnection)new URL(API+path).openConnection();c.setRequestMethod(method);c.setConnectTimeout(12000);c.setReadTimeout(20000);c.setUseCaches(false);c.setRequestProperty("Accept","application/json");if(token!=null&&!token.isEmpty())c.setRequestProperty("Authorization","Bearer "+token);if(body!=null){c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json; charset=UTF-8");try(OutputStream o=c.getOutputStream()){o.write(body.getBytes(StandardCharsets.UTF_8));}}int code=c.getResponseCode();InputStream in=code<400?c.getInputStream():c.getErrorStream();ByteArrayOutputStream out=new ByteArrayOutputStream();if(in!=null){byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1)out.write(b,0,n);in.close();}String s=new String(out.toByteArray(),StandardCharsets.UTF_8);runOnUiThread(()->cb.done(code,s));}catch(Exception e){runOnUiThread(()->toast("تعذر الاتصال بالخادم"));}}).start();}
    private String error(String s){
        try{
            String code=new JSONObject(s).optString("error",s);
            switch(code){
                case "record_not_found":return "السجل غير موجود أو حُذف مسبقًا";
                case "founder_only":return "الحذف متاح للمؤسس فقط";
                case "admin_role_inactive":return "صلاحية المنصب غير نشطة";
                case "admin_session_revoked":return "انتهت صلاحية جلسة الإدارة؛ أعد تسجيل الدخول";
                case "admin_unauthorized":return "سجّل الدخول إلى لوحة المؤسس مجددًا";
                case "invalid_record_id":return "معرّف السجل غير صحيح";
                default:return code;
            }
        }catch(Exception e){return s==null||s.isEmpty()?"الطلب مرفوض":s.length()>180?s.substring(0,180):s;}
    }
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
}