package com.wethaq.app;

import android.app.*;
import android.content.*;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.os.*;
import androidx.core.app.NotificationCompat;
import okhttp3.*;
import org.json.*;
import java.util.LinkedHashSet;
import java.util.concurrent.TimeUnit;

public final class WethaqMessageService extends Service {
    private static final int FOREGROUND_ID=4101;
    private static final int ADMIN_NOTIFICATION_ID_BASE=52000;
    private static final int ACTION_NOTIFICATION_ID_BASE=62000;
    private static final int MISSED_CALL_NOTIFICATION_ID_BASE=72000;
    private static final String SERVICE_CHANNEL="wethaq_service";
    private static final String MESSAGE_CHANNEL="wethaq_messages_v2_default";private static final String MESSAGE_CHANNEL_PREFIX="wethaq_messages_v3_";
    private static final String CALL_CHANNEL="wethaq_calls";
    private static final String LIVE_MESSAGE_ACTION="com.wethaq.MESSAGE_RECEIVED";
    private static final String CALL_SIGNAL_ACTION="com.wethaq.CALL_SIGNAL";
    private final LinkedHashSet<String> seenMessageIds=new LinkedHashSet<>();
    private final LinkedHashSet<String> seenActionIds=new LinkedHashSet<>();
    private final LinkedHashSet<String> seenCallOfferIds=new LinkedHashSet<>();
    private OkHttpClient client;
    private WebSocket socket;
    private boolean stopping;
    private final Handler reconnectHandler=new Handler(Looper.getMainLooper());
    private int reconnectDelayMs=3000;
    private final Runnable reconnectRunnable=()->{if(!stopping&&socket==null)connect();};

    @Override public void onCreate(){super.onCreate();createChannels();client=new OkHttpClient.Builder().pingInterval(20,TimeUnit.SECONDS).retryOnConnectionFailure(true).build();startForeground(FOREGROUND_ID,baseNotification("الاتصال بخدمة الرسائل"));connect();}

    private AudioAttributes notificationAudio(){
        return new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_INSTANT).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
    }
    private String messageChannel(){String u=getSharedPreferences("wethaq",MODE_PRIVATE).getString("message_tone_uri","").trim();return u.isEmpty()?MESSAGE_CHANNEL:MESSAGE_CHANNEL_PREFIX+Integer.toHexString(u.hashCode());}
    private String callChannel(){String u=getSharedPreferences("wethaq",MODE_PRIVATE).getString("ringtone_uri","").trim();return u.isEmpty()?CALL_CHANNEL:"wethaq_calls_v2_"+Integer.toHexString(u.hashCode());}

    private void createChannels(){
        if(Build.VERSION.SDK_INT<26)return;
        NotificationManager nm=getSystemService(NotificationManager.class);
        NotificationChannel service=new NotificationChannel(SERVICE_CHANNEL,"خدمة وَثاق",NotificationManager.IMPORTANCE_LOW);
        service.setSound(null,null);service.setShowBadge(false);nm.createNotificationChannel(service);
        NotificationChannel messages=new NotificationChannel(messageChannel(),"رسائل وَثاق",NotificationManager.IMPORTANCE_HIGH);
        messages.enableVibration(true);String messageUri=getSharedPreferences("wethaq",MODE_PRIVATE).getString("message_tone_uri","");android.net.Uri messageSound=messageUri.isEmpty()?RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION):android.net.Uri.parse(messageUri);messages.setSound(messageSound,notificationAudio());messages.setShowBadge(true);nm.createNotificationChannel(messages);
        NotificationChannel calls=new NotificationChannel(callChannel(),"مكالمات وَثاق",NotificationManager.IMPORTANCE_HIGH);
        calls.enableVibration(true);String ringUri=getSharedPreferences("wethaq",MODE_PRIVATE).getString("ringtone_uri","");android.net.Uri ring=ringUri.isEmpty()?RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE):android.net.Uri.parse(ringUri);calls.setSound(ring,notificationAudio());calls.setShowBadge(true);nm.createNotificationChannel(calls);
    }

    private Notification baseNotification(String text){return new NotificationCompat.Builder(this,SERVICE_CHANNEL).setSmallIcon(android.R.drawable.ic_dialog_email).setContentTitle("وَثاق").setContentText(text).setOngoing(true).setCategory(NotificationCompat.CATEGORY_SERVICE).build();}
    private void connect(){if(stopping)return;String token=getSharedPreferences("wethaq",MODE_PRIVATE).getString("token","");if(token.length()<10){scheduleReconnect();return;}try{Request r=new Request.Builder().url(WethaqConfig.WS).header("Authorization","Bearer "+token).build();socket=client.newWebSocket(r,new WebSocketListener(){@Override public void onOpen(WebSocket w,Response x){reconnectHandler.removeCallbacks(reconnectRunnable);reconnectDelayMs=3000;update("متصل — استقبال الرسائل والمكالمات والإجراءات فعال");syncPendingNotifications();syncPendingCallOffers();}@Override public void onMessage(WebSocket w,String text){handle(text);}@Override public void onClosed(WebSocket w,int code,String reason){socket=null;scheduleReconnect();}@Override public void onFailure(WebSocket w,Throwable t,Response r){socket=null;scheduleReconnect();}});}catch(Exception e){scheduleReconnect();}}
    private void scheduleReconnect(){if(stopping)return;reconnectHandler.removeCallbacks(reconnectRunnable);reconnectHandler.postDelayed(reconnectRunnable,reconnectDelayMs);reconnectDelayMs=Math.min(reconnectDelayMs*2,30000);}
    private void update(String text){NotificationManager nm=getSystemService(NotificationManager.class);if(nm!=null)nm.notify(FOREGROUND_ID,baseNotification(text));}
    private boolean firstTimeAction(String id){synchronized(seenActionIds){if(seenActionIds.contains(id))return false;if(seenActionIds.size()>=256){java.util.Iterator<String> it=seenActionIds.iterator();if(it.hasNext()){it.next();it.remove();}}seenActionIds.add(id);return true;}}
    private boolean firstTimeMessage(String id){if(id==null||id.isEmpty())return true;synchronized(seenMessageIds){if(seenMessageIds.contains(id))return false;if(seenMessageIds.size()>=256){java.util.Iterator<String> it=seenMessageIds.iterator();if(it.hasNext()){it.next();it.remove();}}seenMessageIds.add(id);return true;}}
    private void publishLiveMessage(String senderId,String senderName){if(senderId==null||senderId.isEmpty())return;Intent live=new Intent(LIVE_MESSAGE_ACTION);live.setPackage(getPackageName());live.putExtra("sender_wethaq_id",senderId);live.putExtra("sender_name",senderName==null?"مستخدم":senderName);sendBroadcast(live);}
    private void showMissedCallNotification(String senderId,String senderName){
        if(senderId==null||senderId.isEmpty())return;
        Intent i=new Intent(this,MainActivity.class);
        i.putExtra("notification_target",senderId);
        i.putExtra("notification_name",senderName==null||senderName.isEmpty()?"مستخدم":senderName);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi=PendingIntent.getActivity(this,Math.abs(senderId.hashCode()),i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder b=new NotificationCompat.Builder(this,callChannel())
            .setSmallIcon(android.R.drawable.sym_call_missed)
            .setContentTitle("مكالمة فائتة")
            .setContentText("لم يتم الرد على مكالمة من "+(senderName==null||senderName.isEmpty()?"مستخدم":senderName))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setShowWhen(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MISSED_CALL)
            .setDefaults(NotificationCompat.DEFAULT_ALL);
        NotificationManager nm=getSystemService(NotificationManager.class);
        if(nm!=null)nm.notify(MISSED_CALL_NOTIFICATION_ID_BASE+Math.abs(senderId.hashCode()%1000),b.build());
    }

    private void handle(String text){
        try{
            JSONObject o=new JSONObject(text);String event=o.optString("event");
            if("message".equals(event)){
                JSONObject m=o.optJSONObject("message");String id=m==null?"":m.optString("id","");if(!firstTimeMessage(id))return;
                String sender=m==null?"مستخدم":m.optString("sender_name","مستخدم");String senderId=m==null?"":m.optString("sender_wethaq_id","");String body=m==null?"رسالة جديدة":m.optString("body","");String type=m==null?"text":m.optString("message_type","text");
                String content=body.isEmpty()?("audio".equals(type)?"🎙 رسالة صوتية":"image".equals(type)?"🖼 صورة":"رسالة جديدة"):body;
                saveIncomingContactIfNeeded(senderId,sender);
                if(!"admin_assignment".equals(type)&&!"admin_alert".equals(type))showMessage(sender,senderId,content);
                publishLiveMessage(senderId,sender);
            }else if("action".equals(event)){
                JSONObject a=o.optJSONObject("action");
                if(a==null)return;
                int actionId=a.optInt("id",0);String title=a.optString("title","إجراء إداري");String body=a.optString("body","تم اتخاذ إجراء على حسابك.");String actor=a.optString("actor_name","");
                boolean first=actionId<=0||firstTimeAction(String.valueOf(actionId));
                if(first)showActionNotification(title,actor,body,actionId);
                if(actionId>0){java.util.ArrayList<Integer> acknowledged=new java.util.ArrayList<>();acknowledged.add(actionId);acknowledgeActions(acknowledged);}
            }else if("call".equals(event)){
                JSONObject from=o.optJSONObject("from");String id=from==null?"":from.optString("wethaq_id","");String name=from==null?"مستخدم":from.optString("name","مستخدم");String type=o.optString("type","");String payload=o.optString("payload","");publishCallSignal(id,type,payload,o.optLong("signal_id",0));
                if("offer".equals(type)&&!id.isEmpty()){long offerId=o.optLong("signal_id",0);if(offerId<=0||firstTimeCallOffer(offerId))showIncomingCall(id,name,!payload.contains("m=video"),payload,offerId);}
                else if("end".equals(type)&&!id.isEmpty()){long pending=CallHistory.pendingFor(this,id);if(pending>0){CallHistory.setStatus(this,pending,CallHistory.MISSED);broadcastCallHistoryChanged(id);showMissedCallNotification(id,name);}CallHistory.clearPending(this,id);cancelIncomingCallNotification(id);}
            }
        }catch(Exception ignored){}
    }

    private void saveIncomingContactIfNeeded(String senderId,String senderName){
        if(senderId==null||senderId.trim().isEmpty())return;
        try{
            String ownId=getSharedPreferences("wethaq",MODE_PRIVATE).getString("wethaq_id","");
            if(senderId.equals(ownId))return;
            android.content.SharedPreferences p=getSharedPreferences("wethaq",MODE_PRIVATE);
            JSONArray contacts;
            try{
                contacts=new JSONArray(p.getString("saved_contacts_"+ownId,"[]"));
            }catch(Exception e){
                contacts=new JSONArray();
            }
            for(int i=0;i<contacts.length();i++){
                JSONObject c=contacts.optJSONObject(i);
                if(c!=null&&senderId.equals(c.optString("wethaq_id","")))return;
            }
            JSONObject c=new JSONObject();
            c.put("wethaq_id",senderId);
            c.put("name",senderName==null||senderName.trim().isEmpty()?"مستخدم":senderName.trim());
            contacts.put(c);
            p.edit().putString("saved_contacts_"+ownId,contacts.toString()).apply();
        }catch(Exception ignored){}
    }
    private void publishCallSignal(String senderId,String type,String payload,long signalId){if(senderId==null||senderId.isEmpty()||type==null||type.isEmpty())return;Intent i=new Intent(CALL_SIGNAL_ACTION);i.setPackage(getPackageName());i.putExtra("sender_wethaq_id",senderId);i.putExtra("type",type);i.putExtra("payload",payload==null?"":payload);i.putExtra("signal_id",signalId);sendBroadcast(i);} private void broadcastCallHistoryChanged(String targetId){if(targetId==null||targetId.isEmpty())return;Intent i=new Intent("com.wethaq.CALL_HISTORY_CHANGED");i.setPackage(getPackageName());i.putExtra("target_wethaq_id",targetId);sendBroadcast(i);}

    private void syncPendingNotifications(){
        final String token=getSharedPreferences("wethaq",MODE_PRIVATE).getString("token","");
        if(token.length()<10||client==null)return;
        try{
            Request mr=new Request.Builder().url(WethaqConfig.API+"/api/messages/inbox?pending=1").header("Authorization","Bearer "+token).get().build();
            client.newCall(mr).enqueue(new Callback(){
                @Override public void onFailure(Call call,java.io.IOException e){}
                @Override public void onResponse(Call call,Response response){
                    try(Response rr=response){
                        if(!rr.isSuccessful()||rr.body()==null)return;
                        JSONObject z=new JSONObject(rr.body().string());JSONArray a=z.optJSONArray("messages");java.util.ArrayList<Integer> ids=new java.util.ArrayList<>();
                        if(a!=null)for(int i=0;i<a.length();i++){JSONObject m=a.optJSONObject(i);if(m==null)continue;int id=m.optInt("id",0);String sender=m.optString("sender_name","مستخدم"),senderId=m.optString("sender_wethaq_id",""),body=m.optString("body",""),type=m.optString("message_type","text");String preview=body.isEmpty()?("audio".equals(type)?"🎙 رسالة صوتية":"image".equals(type)?"🖼 صورة":"رسالة جديدة"):body;if(!"admin_assignment".equals(type)&&!"admin_alert".equals(type)&&firstTimeMessage(String.valueOf(id)))showMessage(sender,senderId,preview);if(id>0)ids.add(id);}
                        acknowledgeMessages(ids);
                    }catch(Exception ignored){}
                }
            });
            Request ar=new Request.Builder().url(WethaqConfig.API+"/api/me/actions?pending=1").header("Authorization","Bearer "+token).get().build();
            client.newCall(ar).enqueue(new Callback(){
                @Override public void onFailure(Call call,java.io.IOException e){}
                @Override public void onResponse(Call call,Response response){
                    try(Response rr=response){
                        if(!rr.isSuccessful()||rr.body()==null)return;
                        JSONObject z=new JSONObject(rr.body().string());JSONArray a=z.optJSONArray("actions");java.util.ArrayList<Integer> ids=new java.util.ArrayList<>();
                        if(a!=null)for(int i=0;i<a.length();i++){JSONObject x=a.optJSONObject(i);if(x==null)continue;int id=x.optInt("id",0);if(id>0){showActionNotification(x.optString("title","إجراء إداري"),x.optString("actor_name",""),x.optString("body","تم اتخاذ إجراء على حسابك."),id);ids.add(id);}}
                        acknowledgeActions(ids);
                    }catch(Exception ignored){}
                }
            });
        }catch(Exception ignored){}
    }
    private boolean firstTimeCallOffer(long id){
        String key=String.valueOf(id);
        synchronized(seenCallOfferIds){
            if(seenCallOfferIds.contains(key))return false;
            if(seenCallOfferIds.size()>=256){java.util.Iterator<String> it=seenCallOfferIds.iterator();if(it.hasNext()){it.next();it.remove();}}
            seenCallOfferIds.add(key);return true;
        }
    }

    // Recover calls that were stored while this device had no live WebSocket.
    private void syncPendingCallOffers(){
        final String token=getSharedPreferences("wethaq",MODE_PRIVATE).getString("token","");
        if(token.length()<10||client==null)return;
        Request request=new Request.Builder().url(WethaqConfig.API+"/api/calls/inbox").header("Authorization","Bearer "+token).get().build();
        client.newCall(request).enqueue(new Callback(){
            @Override public void onFailure(Call call,java.io.IOException e){}
            @Override public void onResponse(Call call,Response response){
                try(Response r=response){
                    if(!r.isSuccessful()||r.body()==null)return;
                    JSONArray calls=new JSONObject(r.body().string()).optJSONArray("calls");
                    if(calls==null)return;
                    for(int i=0;i<calls.length();i++){
                        JSONObject callItem=calls.optJSONObject(i);if(callItem==null)continue;
                        long signalId=callItem.optLong("signal_id",0);
                        String senderId=callItem.optString("sender_wethaq_id","");
                        String senderName=callItem.optString("sender_name","مستخدم");
                        String payload=callItem.optString("payload","");
                        if(signalId>0&&!senderId.isEmpty()&&!payload.isEmpty()&&firstTimeCallOffer(signalId)){
                            showIncomingCall(senderId,senderName,!payload.contains("m=video"),payload,signalId);
                        }
                    }
                }catch(Exception ignored){}
            }
        });
    }
    private void acknowledgeMessages(java.util.ArrayList<Integer> ids){if(ids==null||ids.isEmpty())return;String token=getSharedPreferences("wethaq",MODE_PRIVATE).getString("token","");if(token.length()<10)return;try{org.json.JSONArray a=new org.json.JSONArray();for(Integer id:ids)a.put(id);JSONObject body=new JSONObject();body.put("ids",a);Request r=new Request.Builder().url(WethaqConfig.API+"/api/messages/notifications/delivered").header("Authorization","Bearer "+token).header("Content-Type","application/json").post(RequestBody.create(body.toString(),MediaType.parse("application/json"))).build();client.newCall(r).enqueue(new Callback(){@Override public void onFailure(Call c,java.io.IOException e){}@Override public void onResponse(Call c,Response r){r.close();}});}catch(Exception ignored){}}
    private void acknowledgeActions(java.util.ArrayList<Integer> ids){if(ids==null||ids.isEmpty())return;String token=getSharedPreferences("wethaq",MODE_PRIVATE).getString("token","");if(token.length()<10)return;try{org.json.JSONArray a=new org.json.JSONArray();for(Integer id:ids)a.put(id);JSONObject body=new JSONObject();body.put("ids",a);Request r=new Request.Builder().url(WethaqConfig.API+"/api/me/actions/delivered").header("Authorization","Bearer "+token).header("Content-Type","application/json").post(RequestBody.create(body.toString(),MediaType.parse("application/json"))).build();client.newCall(r).enqueue(new Callback(){@Override public void onFailure(Call c,java.io.IOException e){}@Override public void onResponse(Call c,Response r){r.close();}});}catch(Exception ignored){}}
    private void showMessage(String title,String senderId,String body){NotificationCompat.Builder b=new NotificationCompat.Builder(this,messageChannel()).setSmallIcon(android.R.drawable.ic_dialog_email).setContentTitle(title).setContentText(body).setStyle(new NotificationCompat.BigTextStyle().bigText(body)).setAutoCancel(true).setPriority(NotificationCompat.PRIORITY_MAX).setCategory(NotificationCompat.CATEGORY_MESSAGE).setDefaults(NotificationCompat.DEFAULT_ALL);setConversationIntent(b,senderId,title);NotificationManager nm=getSystemService(NotificationManager.class);if(nm!=null)nm.notify((int)(System.currentTimeMillis()&0x7fffffff),b.build());}
    private void showAdminMessageNotification(String title,String sender,String senderId,String body,int messageId){String preview=body==null?"":body.replace('\n',' ').trim();if(preview.length()>140)preview=preview.substring(0,140)+"…";NotificationCompat.Builder b=new NotificationCompat.Builder(this,MESSAGE_CHANNEL).setSmallIcon(android.R.drawable.ic_dialog_alert).setContentTitle(title).setContentText(preview.isEmpty()?"لديك رسالة إدارية جديدة":preview).setStyle(new NotificationCompat.BigTextStyle().bigText(body==null?"":body)).setAutoCancel(true).setPriority(NotificationCompat.PRIORITY_MAX).setCategory(NotificationCompat.CATEGORY_EVENT).setDefaults(NotificationCompat.DEFAULT_ALL);setConversationIntent(b,senderId,sender);NotificationManager nm=getSystemService(NotificationManager.class);if(nm!=null){int id=messageId>0?ADMIN_NOTIFICATION_ID_BASE+messageId:(int)(System.currentTimeMillis()&0x7fffffff);nm.notify(id,b.build());}}
    private void showActionNotification(String title,String actor,String body,int actionId){String full=actor==null||actor.isEmpty()?body:body+"\nالمنفذ: "+actor;NotificationCompat.Builder b=new NotificationCompat.Builder(this,MESSAGE_CHANNEL).setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("🔔 "+title).setContentText(body).setStyle(new NotificationCompat.BigTextStyle().bigText(full)).setAutoCancel(true).setPriority(NotificationCompat.PRIORITY_MAX).setCategory(NotificationCompat.CATEGORY_EVENT).setDefaults(NotificationCompat.DEFAULT_ALL);Intent i=new Intent(this,MainActivity.class);i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP);PendingIntent pi=PendingIntent.getActivity(this,Math.max(1,actionId),i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);b.setContentIntent(pi);NotificationManager nm=getSystemService(NotificationManager.class);if(nm!=null)nm.notify(actionId>0?ACTION_NOTIFICATION_ID_BASE+actionId:(int)(System.currentTimeMillis()&0x7fffffff),b.build());}
    private void setConversationIntent(NotificationCompat.Builder b,String senderId,String title){if(senderId==null||senderId.isEmpty())return;Intent i=new Intent(this,ProfessionalConversationActivity.class);i.putExtra("notification_target",senderId);i.putExtra("notification_name",title);i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP);PendingIntent pi=PendingIntent.getActivity(this,Math.abs(senderId.hashCode()),i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);b.setContentIntent(pi);}
    private void showIncomingCall(String target,String name,boolean audioOnly,String offerPayload,long signalId){long recordId=CallHistory.pendingFor(this,target);if(recordId==0)recordId=CallHistory.record(this,target,name,audioOnly,false,CallHistory.PENDING_INCOMING);Intent i=new Intent(this,VideoCallActivity.class);i.putExtra("target",target);i.putExtra("name",name);i.putExtra("audioOnly",audioOnly);i.putExtra("incomingOffer",offerPayload);i.putExtra("call_record_id",recordId);i.putExtra("call_signal_id",signalId);i.setAction("com.wethaq.OPEN_CALL."+(signalId>0?String.valueOf(signalId):target));i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);PendingIntent pi=PendingIntent.getActivity(this,(target+name).hashCode(),i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);NotificationCompat.Builder b=new NotificationCompat.Builder(this,CALL_CHANNEL).setSmallIcon(android.R.drawable.sym_call_incoming).setContentTitle((audioOnly?"مكالمة صوتية واردة من ":"مكالمة فيديو واردة من ")+name).setContentText("اضغط للرد على المكالمة").setContentIntent(pi).setFullScreenIntent(pi,true).setAutoCancel(true).setPriority(NotificationCompat.PRIORITY_MAX).setCategory(NotificationCompat.CATEGORY_CALL).setOngoing(true).setTimeoutAfter(60000).setDefaults(NotificationCompat.DEFAULT_ALL);NotificationManager nm=getSystemService(NotificationManager.class);if(nm!=null)nm.notify("wethaq_call:"+target+":"+(signalId>0?String.valueOf(signalId):String.valueOf(System.currentTimeMillis())),4102,b.build());}
    private void cancelIncomingCallNotification(String senderId){try{if(senderId==null||senderId.isEmpty())return;NotificationManager nm=getSystemService(NotificationManager.class);if(nm==null)return;if(Build.VERSION.SDK_INT>=23){String prefix="wethaq_call:"+senderId+":";for(android.service.notification.StatusBarNotification active:nm.getActiveNotifications()){String tag=active.getTag();if(tag!=null&&tag.startsWith(prefix))nm.cancel(tag,active.getId());}}else{nm.cancel("wethaq_call:"+senderId,4102);}}catch(Exception ignored){}}
    @Override public int onStartCommand(Intent i,int flags,int startId){stopping=false;if(socket==null)connect();return START_STICKY;}
    @Override public void onDestroy(){stopping=true;reconnectHandler.removeCallbacks(reconnectRunnable);if(socket!=null){socket.close(1000,"service stopped");socket=null;}if(client!=null)client.dispatcher().executorService().shutdown();super.onDestroy();}
    @Override public android.os.IBinder onBind(Intent i){return null;}
}
