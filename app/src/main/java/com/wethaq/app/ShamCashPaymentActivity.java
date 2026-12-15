package com.wethaq.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;

public final class ShamCashPaymentActivity extends Activity {
    private static final String API=WethaqConfig.API;
    private SharedPreferences prefs;
    private String token="",selectedRole="",walletAddress="",requestedRole="";
    private long orderId=0;
    private LinearLayout body,invoiceCard;
    private Spinner roleSpinner;
    private TextView priceView,statusView;
    private EditText transactionField;
    private Button submitButton;
    private final ArrayList<String> roleKeys=new ArrayList<>();
    private boolean claimDialogShown=false;
    private String activeOrderKey(){return "shamcash_active_order_id_"+prefs.getString("wethaq_id","guest");}

    private int dp(int v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
    private TextView text(String value,int size,int color){
        TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);
        t.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);t.setPadding(dp(12),dp(8),dp(12),dp(8));return t;
    }
    private EditText field(String hint){
        EditText e=new EditText(this);e.setHint(hint);e.setTextColor(Color.WHITE);e.setHintTextColor(Color.LTGRAY);
        e.setSingleLine(true);e.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);e.setPadding(dp(14),0,dp(14),0);
        e.setBackgroundResource(R.drawable.bg_wethaq_field);e.setMinHeight(dp(60));return e;
    }
    private Button button(String label){
        Button b=new Button(this);b.setText(label);b.setTextColor(Color.WHITE);b.setTextSize(16);b.setAllCaps(false);
        b.setTypeface(Typeface.DEFAULT,Typeface.BOLD);b.setBackgroundResource(R.drawable.bg_wethaq_button);b.setMinHeight(dp(62));return b;
    }
    private LinearLayout card(String title){
        LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);box.setPadding(dp(12),dp(10),dp(12),dp(12));
        GradientDrawable d=new GradientDrawable();d.setColor(Color.rgb(12,30,43));d.setCornerRadius(dp(18));d.setStroke(dp(1),Color.rgb(212,175,55));box.setBackground(d);
        TextView h=text(title,18,Color.rgb(238,199,91));h.setTypeface(Typeface.DEFAULT,Typeface.BOLD);box.addView(h);return box;
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);prefs=getSharedPreferences("wethaq",MODE_PRIVATE);token=prefs.getString("token","");requestedRole=getIntent().getStringExtra("subscription_role");if(requestedRole==null)requestedRole="";
        if(token.length()<10){finish();return;}
        build();loadPlans();
    }
    private void build(){
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(14),dp(12),dp(14),dp(12));root.setBackgroundResource(R.drawable.bg_wethaq);
        TextView title=text("الاشتراك والدفع عبر شام كاش",22,Color.rgb(238,199,91));title.setGravity(Gravity.CENTER);root.addView(title);
        ScrollView scroll=new ScrollView(this);body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        Button back=button("رجوع");root.addView(back);back.setOnClickListener(v->finish());setContentView(root);
        statusView=text("جارٍ تحميل باقات الاشتراك…",15,Color.LTGRAY);body.addView(statusView);
        LinearLayout steps=card("آلية الدفع والاشتراك");
        steps.addView(text("١. اختر المنصب المطلوب وأنشئ فاتورة مخصصة.\n٢. حوّل المبلغ إلى عنوان الاستقبال في الفاتورة، وانسخ ملاحظة التحويل دون تغيير.\n٣. أدخل رقم عملية شام كاش وأرسله للمراجعة.\n٤. يراجع المؤسس التحويل يدويًا، ولا يتفعّل المنصب قبل اعتماده.\nمدة الفاتورة 30 دقيقة، ومدة الاشتراك سنة بعد الاعتماد.",14,Color.WHITE));
        body.addView(steps);
    }
    private void restoreSavedOrder(String message){
        long saved=prefs.getLong(activeOrderKey(),0);
        if(saved>0){
            orderId=saved;
            statusView.setText(message+" جاري استعادة فاتورتك السابقة…");
            loadExistingOrder();
        }else statusView.setText(message);
    }
    private void loadPlans(){
        request("GET","/api/payments/shamcash/plans",null,(code,raw)->{
            if(code<200||code>=300){
                String reason=error(raw);
                String message="تعذر تحميل باقات الاشتراك. قد لا يكون عنوان استقبال شام كاش مهيأً على الخادم، أو أن تحديث الخادم لم يُنشر بعد. لا تحوّل أي مبلغ قبل ظهور فاتورة صالحة.";
                if(!reason.isEmpty())message+="\nتفاصيل الخادم: "+reason;
                restoreSavedOrder(message);
                return;
            }
            try{
                JSONObject root=new JSONObject(raw);walletAddress=root.optString("walletAddress","");
                JSONArray plans=root.optJSONArray("plans");roleKeys.clear();
                JSONObject requested=null;
                ArrayList<JSONObject> available=new ArrayList<>();
                if(plans!=null)for(int i=0;i<plans.length();i++){
                    JSONObject p=plans.optJSONObject(i);if(p==null)continue;
                    available.add(p);
                    if(requestedRole.equals(p.optString("role","")))requested=p;
                }
                if(!requestedRole.isEmpty()){
                    if(requested==null){
                        statusView.setText("المنصب الذي اخترته غير متاح للاشتراك حاليًا. يرجى مراجعة المؤسس لتفعيل الخطة وتحديد رسمها.");
                        statusView.setTextColor(Color.rgb(255,190,130));
                        if(available.isEmpty())body.addView(text("لا توجد خطط مدفوعة مفعّلة حاليًا.",15,Color.LTGRAY));
                        long saved=prefs.getLong(activeOrderKey(),0);if(saved>0){orderId=saved;loadExistingOrder();}
                        return;
                    }
                    selectedRole=requested.optString("role","");
                    LinearLayout choose=card("المنصب المختار");
                    choose.addView(text(requested.optString("label",selectedRole),19,Color.rgb(255,230,157)));
                    choose.addView(text("رسوم الاشتراك السنوي: "+requested.optLong("priceSyp",0)+" ليرة سورية",17,Color.WHITE));
                    Button create=button("إنشاء فاتورة لهذا المنصب");choose.addView(create);body.addView(choose);
                    create.setOnClickListener(v->{if(selectedRole.isEmpty()){toast("اختر المنصب أولًا");return;}createOrder();});
                    statusView.setText("راجع الرسوم وآلية الدفع أعلاه، ثم أنشئ الفاتورة عند الاستعداد.");
                }else{
                    LinearLayout choose=card("اختر المنصب المطلوب");
                    roleSpinner=new Spinner(this);ArrayList<String> labels=new ArrayList<>();
                    for(JSONObject p:available){
                        String role=p.optString("role","");roleKeys.add(role);
                        labels.add(p.optString("label",role)+" — "+p.optLong("priceSyp",0)+" ل.س سنويًا");
                    }
                    if(labels.isEmpty()){
                        restoreSavedOrder("لا توجد خطط مدفوعة مفعّلة حاليًا. يحدد المؤسس الرسوم ويفتح الاشتراك من لوحة التحكم.");
                        return;
                    }
                    ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,labels);
                    adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);roleSpinner.setAdapter(adapter);
                    choose.addView(roleSpinner);priceView=text(labels.get(0),15,Color.WHITE);choose.addView(priceView);
                    roleSpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
                        public void onItemSelected(android.widget.AdapterView<?> parent,android.view.View v,int position,long id){
                            selectedRole=roleKeys.get(position);priceView.setText(labels.get(position));
                        }
                        public void onNothingSelected(android.widget.AdapterView<?> parent){selectedRole="";}
                    });
                    Button create=button("إنشاء فاتورة تحويل");choose.addView(create);body.addView(choose);
                    create.setOnClickListener(v->{if(selectedRole.isEmpty()){toast("اختر المنصب أولًا");return;}createOrder();});
                    statusView.setText("اختر المنصب لإنشاء فاتورة. لا يتم تفعيل الاشتراك قبل مراجعة التحويل واعتماده من المؤسس.");
                }
                long saved=prefs.getLong(activeOrderKey(),0);
                if(saved>0){orderId=saved;loadExistingOrder();}
            }catch(Exception e){
                statusView.setText("تعذر قراءة باقات الاشتراك. لم يتم إنشاء أي فاتورة.");
                statusView.setTextColor(Color.rgb(255,190,130));
            }
        });
    }
    private void createOrder(){
        try{
            JSONObject payload=new JSONObject().put("role",selectedRole);
            request("POST","/api/payments/shamcash/orders",payload.toString(),(code,raw)->{
                if(code<200||code>=300){try{JSONObject failure=new JSONObject(raw);if("payment_order_already_pending".equals(failure.optString("error"))){orderId=failure.optLong("orderId",0);if(orderId>0){prefs.edit().putLong(activeOrderKey(),orderId).apply();loadExistingOrder();toast("استعدنا فاتورتك السابقة لهذا الحساب.");return;}}}catch(Exception ignored){}toast("تعذر إنشاء الفاتورة: "+error(raw));return;}
                try{JSONObject order=new JSONObject(raw);orderId=order.optLong("id",0);prefs.edit().putLong(activeOrderKey(),orderId).apply();displayInvoice(order);}
                catch(Exception e){toast("تعذر قراءة الفاتورة");}
            });
        }catch(Exception e){toast("تعذر تجهيز طلب الدفع");}
    }
    private void loadExistingOrder(){
        request("GET","/api/payments/shamcash/orders/"+orderId,null,(code,raw)->{
            if(code<200||code>=300){prefs.edit().remove(activeOrderKey()).apply();return;}
            try{JSONObject order=new JSONObject(raw);walletAddress=order.optString("walletAddress",walletAddress);displayInvoice(order);updateOrderStatus(order);}
            catch(Exception ignored){}
        });
    }
    private void displayInvoice(JSONObject order){
        walletAddress=order.optString("walletAddress",walletAddress);
        if(invoiceCard!=null&&invoiceCard.getParent()==body)body.removeView(invoiceCard);
        invoiceCard=card("فاتورة شام كاش رقم "+order.optLong("id"));
        invoiceCard.addView(text("المبلغ المطلوب: "+order.optLong("amountSyp",0)+" ليرة سورية",19,Color.WHITE));
        invoiceCard.addView(text("عنوان الاستقبال:",14,Color.LTGRAY));
        invoiceCard.addView(text(walletAddress,14,Color.rgb(255,230,157)));
        Button copyAddress=button("نسخ عنوان الاستقبال");invoiceCard.addView(copyAddress);
        copyAddress.setOnClickListener(v->copy("عنوان شام كاش",walletAddress));
        String note=order.optString("paymentNote","");
        invoiceCard.addView(text("ملاحظة التحويل المطلوبة:",14,Color.LTGRAY));
        invoiceCard.addView(text(note,18,Color.rgb(78,211,190)));
        Button copyNote=button("نسخ ملاحظة التحويل");invoiceCard.addView(copyNote);copyNote.setOnClickListener(v->copy("ملاحظة التحويل",note));
        invoiceCard.addView(text("تنتهي الفاتورة: "+order.optString("expiresAt",""),13,Color.LTGRAY));
        invoiceCard.addView(text("حوّل المبلغ إلى العنوان أعلاه، واكتب ملاحظة التحويل كما هي. أرسل رقم العملية بعد إتمام التحويل.",14,Color.WHITE));
        transactionField=field("رقم عملية التحويل في شام كاش");transactionField.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        String transaction=order.optString("transactionId","");if(!transaction.isEmpty())transactionField.setText(transaction);
        invoiceCard.addView(transactionField);
        submitButton=button("إرسال رقم العملية للمراجعة");invoiceCard.addView(submitButton);
        Button refresh=button("تحديث حالة الدفع");invoiceCard.addView(refresh);
        submitButton.setOnClickListener(v->submitTransaction());refresh.setOnClickListener(v->refreshOrder());
        body.addView(invoiceCard);
        updateOrderStatus(order);
    }
    private void submitTransaction(){
        if(orderId<1||transactionField==null)return;
        String transaction=transactionField.getText().toString().trim();
        if(!transaction.matches("[A-Za-z0-9_-]{5,64}")){toast("أدخل رقم العملية كما يظهر في إيصال شام كاش.");return;}
        try{
            JSONObject data=new JSONObject().put("transactionId",transaction);
            request("POST","/api/payments/shamcash/orders/"+orderId+"/submit",data.toString(),(code,raw)->{
                if(code>=200&&code<300){toast("تم إرسال رقم العملية للمؤسس للمراجعة.");refreshOrder();}
                else toast("تعذر إرسال رقم العملية: "+error(raw));
            });
        }catch(Exception e){toast("تعذر تجهيز رقم العملية");}
    }
    private void refreshOrder(){
        if(orderId<1)return;
        request("GET","/api/payments/shamcash/orders/"+orderId,null,(code,raw)->{
            if(code<200||code>=300){statusView.setText("تعذر تحديث الحالة: "+error(raw));return;}
            try{JSONObject order=new JSONObject(raw);if(invoiceCard==null)displayInvoice(order);updateOrderStatus(order);}
            catch(Exception e){statusView.setText("تعذر قراءة حالة الدفع.");}
        });
    }
    private void updateOrderStatus(JSONObject order){
        String state=order.optString("status","");
        if("submitted".equals(state)){
            statusView.setText("وصل رقم العملية. طلبك بانتظار مطابقة المؤسس للتحويل.");
            if(submitButton!=null)submitButton.setEnabled(false);if(transactionField!=null)transactionField.setEnabled(false);
        }else if("rejected".equals(state)){
            statusView.setText("لم يتم اعتماد الدفع. السبب: "+order.optString("rejectionReason","راجع المؤسس."));
            prefs.edit().remove(activeOrderKey()).apply();
            if(submitButton!=null)submitButton.setEnabled(false);
        }else if("expired".equals(state)){
            statusView.setText("انتهت صلاحية الفاتورة. أنشئ فاتورة جديدة.");
            prefs.edit().remove(activeOrderKey()).apply();
            if(submitButton!=null)submitButton.setEnabled(false);
        }else if("paid".equals(state)){
            statusView.setText("تم اعتماد الدفع وتفعيل الاشتراك ✓");
            if(submitButton!=null)submitButton.setEnabled(false);
            String claim=order.optString("claimCode","");
            if(!claim.isEmpty()&&!claimDialogShown)showClaimCode(claim);else if(!order.optBoolean("claimCodeAvailable",false))prefs.edit().remove(activeOrderKey()).apply();
        }else statusView.setText("حالة الطلب: "+state);
    }
    private void showClaimCode(String code){
        claimDialogShown=true;
        LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);box.setPadding(dp(10),dp(8),dp(10),dp(8));
        box.addView(text("احفظ رمز المنصب الجديد في مكان آمن. لن يظهر بعد تأكيد استلامه.",15,Color.WHITE));
        TextView codeView=text(code,20,Color.rgb(255,230,157));codeView.setGravity(Gravity.CENTER);codeView.setTextIsSelectable(true);box.addView(codeView);
        Button copy=button("نسخ رمز المنصب");box.addView(copy);copy.setOnClickListener(v->copy("رمز المنصب",code));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("تم اعتماد الاشتراك").setView(box)
            .setPositiveButton("نسخت الرمز وحفظته",(d,w)->ackClaimCode())
            .setNegativeButton("لاحقًا",null).create();
        dialog.setOnDismissListener(d->claimDialogShown=false);dialog.show();
    }
    private void ackClaimCode(){
        if(orderId<1)return;
        request("POST","/api/payments/shamcash/orders/"+orderId+"/claim","{}",(code,raw)->{
            if(code>=200&&code<300){prefs.edit().remove(activeOrderKey()).apply();toast("تم تأكيد استلام رمز المنصب.");refreshOrder();}
            else toast("لم يتم تأكيد استلام الرمز بعد. يمكنك تحديث الحالة لإظهاره مجددًا.");
        });
    }
    private void copy(String label,String value){
        try{ClipboardManager cm=(ClipboardManager)getSystemService(Context.CLIPBOARD_SERVICE);cm.setPrimaryClip(ClipData.newPlainText(label,value));toast("تم نسخ "+label+" ✓");}
        catch(Exception e){toast("تعذر النسخ");}
    }
    private interface Callback{void done(int code,String body);}
    private void request(String method,String path,String body,Callback callback){
        new Thread(()->{
            HttpURLConnection c=null;
            try{
                c=(HttpURLConnection)new URL(API+path).openConnection();c.setRequestMethod(method);c.setConnectTimeout(10000);c.setReadTimeout(15000);
                c.setRequestProperty("Accept","application/json");c.setRequestProperty("Authorization","Bearer "+token);
                if(body!=null){c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json; charset=UTF-8");try(OutputStream o=c.getOutputStream()){o.write(body.getBytes(StandardCharsets.UTF_8));}}
                int code=c.getResponseCode();InputStream in=code>=400?c.getErrorStream():c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream();
                if(in!=null){byte[] bytes=new byte[4096];int n;while((n=in.read(bytes))!=-1)out.write(bytes,0,n);in.close();}
                String response=new String(out.toByteArray(),StandardCharsets.UTF_8);
                runOnUiThread(()->callback.done(code,response));
            }catch(Exception e){runOnUiThread(()->callback.done(0,"{\"error\":\"network_error\"}"));}
            finally{if(c!=null)c.disconnect();}
        }).start();
    }
    private String error(String raw){try{return new JSONObject(raw).optString("error","تعذر تنفيذ الطلب");}catch(Exception e){return "تعذر تنفيذ الطلب";}}
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
}
