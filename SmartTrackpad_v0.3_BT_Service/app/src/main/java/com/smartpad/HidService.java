package com.smartpad;

import android.app.*;
import android.bluetooth.*;
import android.content.*;
import android.os.*;
import android.util.Log;
import java.util.*;

/** Owns the classic HID profile independently of the trackpad Activity. */
public final class HidService extends Service {
    private static final String TAG = "SmartTrackpadHID";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final LocalBinder binder = new LocalBinder();
    private BluetoothAdapter adapter;
    private BluetoothHidDevice hid;
    private BluetoothDevice host;
    private boolean registered, pending, opening, stopped, foreground, bootMode;
    private int generation, profileGeneration, attempts;
    private String status = "Starting Bluetooth service…";
    private Listener listener;
    private byte[] mouseState = new byte[4], keyboardState = new byte[8];
    // Independent standard mouse (ID 1) and keyboard (ID 2) report map.
    private static final byte[] DESCRIPTOR = new byte[]{5,1,9,2,(byte)161,1,(byte)133,1,9,1,(byte)161,0,5,9,25,1,41,3,21,0,37,1,(byte)149,3,117,1,(byte)129,2,(byte)149,1,117,5,(byte)129,3,5,1,9,48,9,49,9,56,21,(byte)129,37,127,117,8,(byte)149,3,(byte)129,6,(byte)192,(byte)192,5,1,9,6,(byte)161,1,(byte)133,2,5,7,25,(byte)224,41,(byte)231,21,0,37,1,117,1,(byte)149,8,(byte)129,2,(byte)149,1,117,8,(byte)129,3,5,8,25,1,41,5,(byte)149,5,117,1,(byte)145,2,(byte)149,1,117,3,(byte)145,3,5,7,(byte)149,6,117,8,21,0,37,101,25,0,41,101,(byte)129,0,(byte)192};
    interface Listener { void changed(String text); }
    final class LocalBinder extends Binder { HidService service(){return HidService.this;} }
    @Override public IBinder onBind(Intent intent){return binder;}
    @Override public int onStartCommand(Intent intent,int flags,int id){
        if(intent!=null && "com.smartpad.STOP".equals(intent.getAction())){stopSelf();return START_NOT_STICKY;}
        if(!foreground){
            NotificationManager nm=getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel("hid","Trackpad connection",NotificationManager.IMPORTANCE_LOW));
            PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,HidService.class).setAction("com.smartpad.STOP"),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            Notification n=new Notification.Builder(this,"hid").setSmallIcon(android.R.drawable.ic_menu_manage).setContentTitle("Smart Trackpad").setContentText("Bluetooth mouse and keyboard service").setContentIntent(open).setOngoing(true).addAction(new Notification.Action.Builder(null,"Stop",stop).build()).build();
            try{startForeground(41,n);foreground=true;}catch(RuntimeException e){update("Foreground service failed: "+e.getClass().getSimpleName());stopSelf();return START_NOT_STICKY;}
        }
        ensure();return START_NOT_STICKY;
    }
    void listen(Listener l){listener=l;if(l!=null)l.changed(status);}
    boolean ready(){return registered;}
    boolean connected(){return host!=null;}
    String name(BluetoothDevice d){try{String n=d.getName();return n==null?d.getAddress():n;}catch(Exception e){return "PC";}}
    private void update(String s){status=s;Log.i(TAG,s);if(listener!=null)listener.changed(s);}
    private final Runnable again=()->ensure();
    private void schedule(){handler.removeCallbacks(again);handler.postDelayed(again,1000);}
    void ensure(){
        if(stopped||!foreground||registered||pending||opening)return;
        try{
            adapter=getSystemService(BluetoothManager.class).getAdapter();
            if(adapter==null||!adapter.isEnabled()){update("Bluetooth is off");return;}
            if(hid!=null){register();return;}
            if(attempts>=3){update("HID profile unavailable — Retry Bluetooth");return;}
            opening=true;final int pg=++profileGeneration;update("Opening classic HID profile…");
            boolean accepted=adapter.getProfileProxy(this,new BluetoothProfile.ServiceListener(){
                @Override public void onServiceConnected(int p,BluetoothProfile proxy){handler.post(()->{
                    if(p!=BluetoothProfile.HID_DEVICE)return;
                    if(stopped||pg!=profileGeneration){try{adapter.closeProfileProxy(p,proxy);}catch(Exception ignored){}return;}
                    opening=false;hid=(BluetoothHidDevice)proxy;register();
                });}
                @Override public void onServiceDisconnected(int p){handler.post(()->{
                    if(stopped||pg!=profileGeneration)return;
                    opening=false;hid=null;host=null;registered=false;pending=false;generation++;update("HID profile disconnected");schedule();
                });}
            },BluetoothProfile.HID_DEVICE);
            if(!accepted){opening=false;attempts++;update("HID profile request rejected");schedule();}
            else handler.postDelayed(()->{if(!stopped&&opening&&pg==profileGeneration){opening=false;profileGeneration++;attempts++;update("HID profile timed out");schedule();}},8000);
        }catch(Exception e){opening=false;update("HID profile error: "+e);}
    }
    private void register(){
        if(stopped||hid==null||registered||pending)return;
        if(attempts>=3){update("HID registration failed — stop other mouse apps, then Retry Bluetooth");return;}
        attempts++;pending=true;final int g=++generation;update("Registering classic HID ("+attempts+"/3)…");
        try{
            BluetoothHidDeviceAppSdpSettings sdp=new BluetoothHidDeviceAppSdpSettings("Smart Trackpad","Bluetooth mouse and keyboard","SmartPad",(byte)0xC0,DESCRIPTOR);
            BluetoothHidDeviceAppQosSettings qos=new BluetoothHidDeviceAppQosSettings(1,800,32,2000,-1,-1);
            boolean accepted=hid.registerApp(sdp,null,qos,handler::post,new BluetoothHidDevice.Callback(){
                private boolean valid(){return !stopped&&g==generation&&hid!=null;}
                @Override public void onAppStatusChanged(BluetoothDevice d,boolean active){
                    if(!valid())return;pending=false;registered=active;
                    if(active){attempts=0;update("HID ready — pair PC");try{List<BluetoothDevice> connected=hid.getConnectedDevices();if(!connected.isEmpty())setHost(connected.get(0));}catch(Exception e){Log.w(TAG,"Host check",e);}}
                    else{host=null;update("HID registration lost");schedule();}
                }
                @Override public void onConnectionStateChanged(BluetoothDevice d,int state){
                    if(!valid())return;
                    if(state==BluetoothProfile.STATE_CONNECTED)setHost(d);
                    else if(state==BluetoothProfile.STATE_CONNECTING)update("Connecting: "+name(d));
                    else if(state==BluetoothProfile.STATE_DISCONNECTED){if(d.equals(host))host=null;update(registered?"HID ready — PC disconnected":"HID not registered");}
                }
                @Override public void onGetReport(BluetoothDevice d,byte type,byte id,int size){
                    if(!valid())return;try{
                        byte[] data=null;
                        if(type==1){if(id==1)data=mouseState.clone();else if(id==2)data=keyboardState.clone();else if(bootMode&&id==0)data=new byte[8];}
                        else if(type==2&&id==2)data=new byte[1];
                        if(data==null)hid.reportError(d,(byte)2);else hid.replyReport(d,type,id,size>0&&size<data.length?Arrays.copyOf(data,size):data);
                    }catch(Exception e){Log.w(TAG,"Get report",e);}
                }
                @Override public void onSetReport(BluetoothDevice d,byte type,byte id,byte[] data){if(valid())try{hid.reportError(d,(byte)(type==2&&(id==2||bootMode&&id==0)?0:2));}catch(Exception e){Log.w(TAG,"Set report",e);}}
                @Override public void onSetProtocol(BluetoothDevice d,byte protocol){if(valid()){bootMode=protocol==0;Log.i(TAG,"Protocol: "+protocol);}}
                @Override public void onVirtualCableUnplug(BluetoothDevice d){if(valid()){if(d.equals(host))host=null;update("PC removed HID pairing — pair again");}}
            });
            if(!accepted){pending=false;update("registerApp returned false ("+attempts+"/3)");schedule();}
            else handler.postDelayed(()->{if(!stopped&&pending&&g==generation){pending=false;generation++;try{hid.unregisterApp();}catch(Exception ignored){}update("HID registration callback timed out");schedule();}},8000);
        }catch(Exception e){pending=false;update("HID registration error: "+e);schedule();}
    }
    private void setHost(BluetoothDevice d){host=d;bootMode=false;mouseState=new byte[4];keyboardState=new byte[8];update("Connected: "+name(d));}
    void retry(){
        if(stopped)return;if(registered){update(host==null?"HID ready — pair PC":"Connected: "+name(host));return;}
        attempts=0;pending=false;generation++;handler.removeCallbacks(again);
        if(opening){opening=false;profileGeneration++;}
        if(hid!=null)try{hid.unregisterApp();}catch(Exception ignored){}
        update("Retrying Bluetooth…");schedule();
    }
    List<BluetoothDevice> paired(){try{return new ArrayList<>(adapter.getBondedDevices());}catch(Exception e){update("Paired devices: "+e);return Collections.emptyList();}}
    void connect(BluetoothDevice d){if(!registered||hid==null)return;try{if(hid.getConnectionState(d)==BluetoothProfile.STATE_CONNECTED)setHost(d);else if(hid.connect(d))update("Connecting: "+name(d));else update("Connection rejected — remove old pairing and pair again");}catch(Exception e){update("Connection: "+e);}}
    void disconnect(){if(hid!=null&&host!=null)try{hid.disconnect(host);}catch(Exception e){update("Disconnect: "+e);}}
    void send(int id,byte[] data){if(!registered||hid==null||host==null)return;try{
        if(id==1)mouseState=new byte[]{data[0],0,0,0};else if(id==2)keyboardState=data.clone();
        // In boot protocol, send only the standard boot mouse/keyboard report.
        if(bootMode){if(id==1)data=Arrays.copyOf(data,3);}
        if(!hid.sendReport(host,id,data))Log.w(TAG,"sendReport rejected: "+id);
    }catch(Exception e){Log.w(TAG,"sendReport",e);}}
    @Override public void onDestroy(){stopped=true;generation++;profileGeneration++;handler.removeCallbacksAndMessages(null);listener=null;try{if(hid!=null){hid.unregisterApp();adapter.closeProfileProxy(BluetoothProfile.HID_DEVICE,hid);}}catch(Exception e){Log.w(TAG,"Cleanup",e);}stopForeground(true);super.onDestroy();}
}
