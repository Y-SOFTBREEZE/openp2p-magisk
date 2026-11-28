package o2p;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.os.IBinder;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;

/**
 * 由 app_process 以 root 身份运行，给模块发一条真正的常驻通知。
 *
 * 为什么不用 `cmd notification post`：它是 AOSP 的调试命令，参数里没有 ongoing
 * （FLAG_ONGOING_EVENT），发出来的通知一定能被划掉。要"划不掉"只能自己构造
 * Notification 对象，root 下就是 app_process + 这个 dex。
 *
 * 拿系统 Context 有两条路：先试轻的（只建 ContextImpl 不 attach），再试 systemMain
 * （会走 attach，在非 system_server 进程里经常抛 "Unable to create application"）。
 * 两条都失败就完全绕开 Context，用 binder 直调 INotificationManager，代价是点通知
 * 不跳转（PendingIntent 必须要 Context）。
 *
 * 用法：
 *   app_process /system/bin o2p.Notify <正文> [包名/类名]
 *   app_process /system/bin o2p.Notify --cancel
 */
public class Notify {

    private static final String CHANNEL = "o2p_status";
    private static final String TAG = "openp2p";
    private static final int ID = 1;
    private static final String PKG = "android";

    public static void main(String[] args) {
        String text = args.length > 0 ? args[0] : "";
        String comp = args.length > 1 ? args[1] : "";
        try {
            Context ctx = firstContext();
            if (ctx != null) {
                viaContext(ctx, text, comp);
            } else {
                viaBinder(text);
            }
        } catch (Throwable t) {
            t.printStackTrace();
            System.exit(3);
        }
        System.exit(0);
    }

    // ---------------------------------------------------------------- 有 Context

    private static void viaContext(Context ctx, String text, String comp) throws Exception {
        NotificationManager nm =
                (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (isCancel(text)) {
            nm.cancel(TAG, ID);
            return;
        }
        nm.createNotificationChannel(channel());

        Notification.Builder b = new Notification.Builder(ctx, CHANNEL)
                .setContentTitle("OpenP2P")
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setSmallIcon(Icon.createWithResource(PKG, iconId()))
                .setOngoing(true)          // 这就是"划不掉"的来源
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setCategory(Notification.CATEGORY_SERVICE);

        if (comp.contains("/")) {
            String[] pair = comp.split("/", 2);
            Intent it = new Intent(Intent.ACTION_MAIN);
            it.setClassName(pair[0], pair[1]);
            it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            b.setContentIntent(PendingIntent.getActivity(ctx, 0, it,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        }
        nm.notify(TAG, ID, b.build());
    }

    private static NotificationChannel channel() {
        NotificationChannel ch = new NotificationChannel(
                CHANNEL, "OpenP2P 连接状态", NotificationManager.IMPORTANCE_LOW);
        // LOW + 无声音：正文每半分钟刷一次，不能每次都响
        ch.setSound(null, null);
        ch.enableVibration(false);
        ch.setShowBadge(false);
        ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        return ch;
    }

    /** 轻的那条：只建 ContextImpl，不做 attach */
    private static Context contextViaImpl() throws Exception {
        Class<?> atc = Class.forName("android.app.ActivityThread");
        Constructor<?> c = atc.getDeclaredConstructor();
        c.setAccessible(true);
        Object thread = c.newInstance();
        Class<?> ci = Class.forName("android.app.ContextImpl");
        Method m = ci.getDeclaredMethod("createSystemContext", atc);
        m.setAccessible(true);
        return (Context) m.invoke(null, thread);
    }

    /** 重的那条：systemMain 会 attach 进程 */
    private static Context contextViaSystemMain() throws Exception {
        Class<?> at = Class.forName("android.app.ActivityThread");
        Object thread = at.getDeclaredMethod("systemMain").invoke(null);
        return (Context) at.getMethod("getSystemContext").invoke(thread);
    }

    private interface CtxFactory {
        Context make() throws Exception;
    }

    /** 卡住的调用不能拖死整个进程：丢到守护线程里最多等 4 秒 */
    private static Context firstContext() {
        // 不用 lambda / 方法引用：android.jar 里没有 LambdaMetafactory，javac 编不过
        CtxFactory[] ways = new CtxFactory[]{
                new CtxFactory() {
                    public Context make() throws Exception {
                        return contextViaImpl();
                    }
                },
                new CtxFactory() {
                    public Context make() throws Exception {
                        return contextViaSystemMain();
                    }
                }
        };
        for (int i = 0; i < ways.length; i++) {
            final CtxFactory f = ways[i];
            final Context[] out = new Context[1];
            Thread t = new Thread(new Runnable() {
                public void run() {
                    try {
                        out[0] = f.make();
                    } catch (Throwable ignored) {
                        // 换下一条路
                    }
                }
            });
            t.setDaemon(true);
            t.start();
            try {
                t.join(4000);
            } catch (InterruptedException ignored) {
                // 继续等下一条
            }
            if (out[0] != null) return out[0];
            t.interrupt();
        }
        return null;
    }

    // ---------------------------------------------------------------- 没 Context

    /** 绕开 Context 直接走 binder。通知照样能常驻，只是点它不会跳转。 */
    private static void viaBinder(String text) throws Exception {
        Object nm = notificationService();
        ensureRemoteChannel(nm);
        if (isCancel(text)) {
            callCancel(nm);
            return;
        }
        callEnqueue(nm, buildNotification(text));
    }

    private static Object notificationService() throws Exception {
        Class<?> sm = Class.forName("android.os.ServiceManager");
        IBinder binder = (IBinder) sm.getMethod("getService", String.class).invoke(null, "notification");
        if (binder == null) throw new IllegalStateException("拿不到 notification 服务");
        Class<?> stub = Class.forName("android.app.INotificationManager$Stub");
        return stub.getMethod("asInterface", IBinder.class).invoke(null, binder);
    }

    private static Notification buildNotification(String text) throws Exception {
        Class<?> nc = Class.forName("android.app.Notification");
        Notification n = (Notification) nc.getDeclaredConstructor().newInstance();

        Bundle ex = new Bundle();
        ex.putCharSequence("android.title", "OpenP2P");
        ex.putCharSequence("android.text", text);
        ex.putCharSequence("android.bigText", text);
        ex.putString("android.template", "android.app.Notification$BigTextStyle");
        ex.putBoolean("android.showWhen", false);

        set(n, "channelId", CHANNEL);
        set(n, "extras", ex);
        set(n, "when", 0L);
        set(n, "priority", Notification.PRIORITY_LOW);
        set(n, "flags", Notification.FLAG_ONGOING_EVENT
                | Notification.FLAG_NO_CLEAR | Notification.FLAG_ONLY_ALERT_ONCE);
        set(n, "icon", smallIcon());
        return n;
    }

    private static void ensureRemoteChannel(Object nm) throws Exception {
        Class<?> ncc = Class.forName("android.app.NotificationChannel");
        Object ch = ncc.getConstructor(String.class, CharSequence.class, int.class)
                .newInstance(CHANNEL, "OpenP2P 连接状态", 2 /* IMPORTANCE_LOW */);
        Method setSound = ncc.getMethod("setSound",
                Class.forName("android.net.Uri"), Class.forName("android.media.AudioAttributes"));
        setSound.invoke(ch, null, null);
        ncc.getMethod("enableVibration", boolean.class).invoke(ch, false);
        ncc.getMethod("setShowBadge", boolean.class).invoke(ch, false);

        ArrayList<Object> list = new ArrayList<>();
        list.add(ch);
        for (Method x : nm.getClass().getMethods()) {
            if (x.getName().equals("createNotificationChannels")) {
                x.invoke(nm, PKG, list);
                return;
            }
        }
    }

    private static void callEnqueue(Object nm, Notification n) throws Exception {
        for (Method m : nm.getClass().getMethods()) {
            if (!m.getName().equals("enqueueNotificationWithTag")) continue;
            Class<?>[] p = m.getParameterTypes();
            if (p.length != 6 || p[0] != String.class || p[3] != int.class) continue;
            m.invoke(nm, PKG, PKG, TAG, ID, n, 0);
            return;
        }
        throw new IllegalStateException("找不到 enqueueNotificationWithTag");
    }

    private static void callCancel(Object nm) throws Exception {
        for (Method m : nm.getClass().getMethods()) {
            if (!m.getName().equals("cancel")) continue;
            Class<?>[] p = m.getParameterTypes();
            if (p.length != 4 || p[0] != String.class || p[2] != int.class) continue;
            m.invoke(nm, PKG, TAG, ID, 0);
            return;
        }
        throw new IllegalStateException("找不到 cancel");
    }

    // ---------------------------------------------------------------- 小工具

    private static boolean isCancel(String text) {
        return "--cancel".equals(text) || text.isEmpty();
    }

    private static void set(Object o, String field, Object v) throws Exception {
        java.lang.reflect.Field f = o.getClass().getField(field);
        f.set(o, v);
    }

    /** stat_sys_download 是 @hide 资源，id 各版本不同；拿不到就退回公开的那个 */
    private static int iconId() {
        try {
            Class<?> res = Class.forName("android.content.res.Resources");
            Object sys = res.getMethod("getSystem").invoke(null);
            int id = (Integer) res.getMethod("getIdentifier", String.class, String.class, String.class)
                    .invoke(sys, "stat_sys_download", "drawable", "android");
            if (id != 0) return id;
        } catch (Throwable ignored) {
            // 用下面的兜底
        }
        return android.R.drawable.ic_dialog_info;
    }

    private static Object smallIcon() throws Exception {
        Class<?> ic = Class.forName("android.graphics.drawable.Icon");
        return ic.getMethod("createWithResource", String.class, int.class)
                .invoke(null, PKG, iconId());
    }
}
