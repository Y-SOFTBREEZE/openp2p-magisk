package o2p;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Process;

/**
 * 由 app_process 以 root 身份运行，给模块发一条真正的常驻通知。
 *
 * 为什么不用 `cmd notification post`：它是 AOSP 的通用调试命令，参数里根本没有
 * ongoing（FLAG_ONGOING_EVENT），通知一定能被划掉。要"划不掉"只能自己构造
 * Notification 对象，而这需要一个 Java 运行时，root 下就是 app_process + 这个 dex。
 *
 * 用法：
 *   app_process /system/bin o2p.Notify <正文> [包名/类名]
 *   app_process /system/bin o2p.Notify --cancel
 *
 * 正文为空时取消。第二个参数给了就点通知跳过去（管理器主界面）。
 * 成功返回 0，失败把堆栈打到 stderr 并返回 1。
 */
public class Notify {

    private static final String CHANNEL = "o2p_status";
    private static final String TAG = "openp2p";
    private static final int ID = 1;

    public static void main(String[] args) {
        try {
            String text = args.length > 0 ? args[0] : "";
            Context ctx = systemContext();
            NotificationManager nm =
                    (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);

            if ("--cancel".equals(text) || text.isEmpty()) {
                nm.cancel(TAG, ID);
                return;
            }

            NotificationChannel ch = new NotificationChannel(
                    CHANNEL, "OpenP2P 连接状态", NotificationManager.IMPORTANCE_LOW);
            // LOW + 无声音：每 20 秒刷新一次正文，不能每次都响
            ch.setSound(null, null);
            ch.enableVibration(false);
            ch.setShowBadge(false);
            ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            nm.createNotificationChannel(ch);

            Notification.Builder b = new Notification.Builder(ctx, CHANNEL)
                    .setContentTitle("OpenP2P")
                    .setContentText(text)
                    .setStyle(new Notification.BigTextStyle().bigText(text))
                    .setSmallIcon(icon(ctx))
                    .setOngoing(true)          // 这就是"划不掉"的来源
                    .setOnlyAlertOnce(true)
                    .setShowWhen(false)
                    .setCategory(Notification.CATEGORY_SERVICE);

            if (args.length > 1 && args[1].contains("/")) {
                String[] pair = args[1].split("/", 2);
                Intent it = new Intent(Intent.ACTION_MAIN);
                it.setClassName(pair[0], pair[1]);
                it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                b.setContentIntent(PendingIntent.getActivity(ctx, 0, it,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
            }

            nm.notify(TAG, ID, b.build());
        } catch (Throwable t) {
            t.printStackTrace();
            Process.killProcess(Process.myPid());
            System.exit(1);
        }
        System.exit(0);
    }

    /**
     * app_process 里没有 Application，拿系统 Context 只能走 ActivityThread。
     * 这个是 @hide，编译期看不到，只能反射。
     */
    private static Context systemContext() throws Exception {
        Class<?> at = Class.forName("android.app.ActivityThread");
        Object thread = at.getDeclaredMethod("systemMain").invoke(null);
        return (Context) at.getMethod("getSystemContext").invoke(thread);
    }

    /** stat_sys_download 是 @hide 资源，id 各版本不同，只能运行时按名字查 */
    private static int icon(Context ctx) {
        int id = ctx.getResources().getIdentifier("stat_sys_download", "drawable", "android");
        return id != 0 ? id : android.R.drawable.ic_dialog_info;
    }
}
