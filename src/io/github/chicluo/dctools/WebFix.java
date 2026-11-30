package io.github.chicluo.dctools;

import android.os.Handler;
import android.os.Looper;
import android.webkit.WebView;

/**
 * 修 App 内嵌 H5（dancewebdemo-cdn）的两个毛病。
 *
 * 1) 路由进度条卡住
 *    #router-loadding > .loadding 是路由切换的进度条（绿色 #47B14B）。
 *    正常应该走到 100% 后淡出隐藏，但实际经常停在 100% 不消失，
 *    从「查找舞立方」这类子页返回首页时尤其明显。
 *
 * 2) 首页 hash 指向不存在的路由导致白屏
 *    App 重载 H5 时给的地址是 #//pages/home/home（双斜杠），
 *    而 uni-app 的路由表里首页是 "/"，没有 /pages/home/home，
 *    于是 Vue 匹配不到组件、整个 #app 空白，只剩标题和绿条。
 *
 * 两处都用注入 JS 兜底：不动远程资源，只在本地把状态纠正回来。
 */
final class WebFix {

    /** 注入时机：H5 首屏可能很慢，多打几枪。JS 幂等，重复执行无副作用。 */
    private static final long[] DELAYS = {1500L, 4000L, 8000L};

    /**
     * 同一个 WebView 两次注入的最小间隔。
     *
     * onResume 会遍历 View 树注入、onPageFinished 也会注入，而 onResume 触发频繁，
     * 不节流的话一次启动能打几十枪，日志刷屏、还白耗 JS 执行。
     * 间隔取 5s：页面重载本身要 1–2s，不会漏掉真正的加载；
     * 真到了新文档（__dcFixInjected 丢了）也早过 5s 了。
     */
    private static final long MIN_GAP_MS = 5000L;

    /** WebView -> 上次注入时间。WeakHashMap 避免把 Activity 拖住。 */
    private static final java.util.WeakHashMap<WebView, Long> LAST_INJECT =
            new java.util.WeakHashMap<WebView, Long>();

    private WebFix() {
    }

    /** 注入用的 JS。幂等：重复注入只看 __dcFixInjected 标记。 */
    private static final String JS =
            "(function(){" +
            "if(window.__dcFixInjected)return 'already';" +
            "window.__dcFixInjected=true;" +
            "try{console.log('[DCFIX] injected hash='+location.hash);}catch(e){}" +
            // --- 1) 进度条卡住就清掉 ---
            // 不能只看「到没到 100%」：实测从子页返回时会停在 55% 之类的位置不动。
            // 判据改成「宽度超过 1.5 秒没有变化且不为 0」。
            "var lastW=-1,lastT=0;" +
            "setInterval(function(){" +
            "  var w=document.getElementById('router-loadding');" +
            "  if(!w){lastW=-1;return;}" +
            "  var b=w.querySelector('.loadding');" +
            "  if(!b){lastW=-1;return;}" +
            "  var cw=Math.round(b.getBoundingClientRect().width);" +
            "  if(cw!==lastW){lastW=cw;lastT=Date.now();return;}" +
            "  if(cw>0&&Date.now()-lastT>1500){" +
            "    w.style.display='none';b.style.width='0px';lastW=-1;" +
            "  }" +
            "},400);" +
            // --- 2) hash 指向不存在的路由就退回首rates ---
            "function fixHash(){" +
            "  var rs=(window.__uniRoutes||[]).map(function(r){return r.path;});" +
            "  if(!rs.length)return false;" +
            "  var h=location.hash;" +
            "  if(h.indexOf('#//')!==0)return false;" +
            "  var p=h.slice(1).split('?')[0].replace(/^\\/+/, '/');" +
            "  if(rs.indexOf(p)!==-1)return false;" +
            "  if(rs.indexOf('/')===-1)return false;" +
            "  location.hash='#/';return true;" +
            "}" +
            // 路由表可能比本脚本晚就绪，轮询到有为止
            "var tries=0;" +
            "var t=setInterval(function(){" +
            "  tries++;" +
            "  if((window.__uniRoutes||[]).length){clearInterval(t);fixHash();}" +
            "  else if(tries>40){clearInterval(t);}" +
            "},500);" +
            "window.addEventListener('hashchange',function(){setTimeout(fixHash,50);});" +
            // --- 3) 主动补刀：路由空闲时把残留的进度条扫掉 ---
            // 上面的轮询只处理「停住不动」，漏了「一直在慢慢爬」的情况。
            // 路由已经稳定（hash 没变且 #app 有内容）时，条还在就直接清。
            "var lastHref=location.href,stableSince=Date.now();" +
            "var sweep=setInterval(function(){" +
            "  if(location.href!==lastHref){lastHref=location.href;stableSince=Date.now();return;}" +
            "  if(Date.now()-stableSince<1200)return;" +
            "  var w=document.getElementById('router-loadding');" +
            "  if(!w){return;}" +
            "  var b=w.querySelector('.loadding');" +
            "  if(!b){return;}" +
            "  if(Math.round(b.getBoundingClientRect().width)>0){" +
            "    w.style.display='none';b.style.width='0px';" +
            "  }" +
            "},1200);" +
            "setTimeout(function(){clearInterval(sweep);},120000);" +
            "})();";

    /** 对 WebView 注入；多点重试，页面加载慢也能覆盖到。JS 自身幂等。 */
    static void inject(final WebView wv) {
        if (wv == null) {
            return;
        }
        // 5 秒内的重复调用直接吞掉：onResume 和 onPageFinished 会叠着来
        long now = System.currentTimeMillis();
        synchronized (LAST_INJECT) {
            Long last = LAST_INJECT.get(wv);
            if (last != null && now - last < MIN_GAP_MS) {
                return;
            }
            LAST_INJECT.put(wv, now);
        }
        // 1.5s / 4s / 8s 各来一次：H5 首屏可能很慢，注入早了上下文会被冲掉
        for (long delay : DELAYS) {
            try {
                Handler h = new Handler(Looper.getMainLooper());
                h.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            // 带回调：JS 有没有真执行，日志里能看见。
                            // 结果 'already' 说明这一枪打在已修好的文档上，不打日志。
                            wv.evaluateJavascript(JS, new android.webkit.ValueCallback<String>() {
                                @Override
                                public void onReceiveValue(String v) {
                                    if (v != null && v.indexOf("already") >= 0) {
                                        return;
                                    }
                                    XposedLog.i("DC-Tools", "inject result=" + v
                                            + " url=" + wv.getUrl());
                                }
                            });
                        } catch (Throwable t) {
                            XposedLog.e("DC-Tools", "inject failed: " + t);
                        }
                    }
                }, delay);
            } catch (Throwable t) {
                XposedLog.e("DC-Tools", "inject schedule failed: " + t);
            }
        }
    }

    /**
     * 把 App 给错的 H5 地址改回来：#//pages/home/home → #/。
     *
     * 和注入 JS 的区别：这是加载前就改，不依赖页面里 JS 能不能跑起来，
     * 所以「部分能回主页」那种时好时坏的情况靠它兜。
     */
    static String fixUrl(String url) {
        if (url == null) {
            return null;
        }
        int i = url.indexOf("#//pages/home/home");
        if (i < 0) {
            return url;
        }
        String fixed = url.substring(0, i) + "#/" + url.substring(i + "#//pages/home/home".length());
        XposedLog.i("DC-Tools", "url fixed: " + url + " -> " + fixed);
        return fixed;
    }

    /** 遍历 View 树，给所有 WebView 注入（Activity.onResume 时兜底）。 */
    static void injectInTree(android.view.View root) {
        if (root == null) {
            return;
        }
        if (root instanceof WebView) {
            inject((WebView) root);
            return;
        }
        if (root instanceof android.view.ViewGroup) {
            android.view.ViewGroup vg = (android.view.ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) {
                injectInTree(vg.getChildAt(i));
            }
        }
    }
}