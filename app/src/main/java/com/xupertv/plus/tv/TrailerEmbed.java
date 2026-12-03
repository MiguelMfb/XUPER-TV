package com.xupertv.plus.tv;

import java.util.regex.*;

/** Only trusted TMDB YouTube IDs enter the embedded player. No external intents. */
public final class TrailerEmbed {
    public static final String ORIGIN = "https://com.xupertv.plus.tv/";
    public static String videoId(String url) {
        Matcher m = Pattern.compile("^https://www\\.youtube\\.com/watch\\?v=([A-Za-z0-9_-]{6,20})$").matcher(url == null ? "" : url);
        if (!m.matches()) throw new IllegalArgumentException("Tráiler no válido.");
        return m.group(1);
    }
    public static String html(String id) {
        if (id == null || !id.matches("[A-Za-z0-9_-]{6,20}")) throw new IllegalArgumentException("Tráiler no válido.");
        return """
            <!doctype html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'>
            <meta name='referrer' content='strict-origin'><style>
            html,body{margin:0;width:100%%;height:100%%;background:#000;overflow:hidden}
            #video,iframe{position:absolute;inset:0;width:100%%!important;height:100%%!important;border:0}
            #error{display:none;position:absolute;inset:0;z-index:5;background:#081427e8;color:#ddecff;
              font:18px sans-serif;padding:32px;box-sizing:border-box;align-items:center;justify-content:center;text-align:center}
            </style></head><body><div id='video'></div><div id='error'></div><script>
            var p;function resize(){if(p&&p.setSize)p.setSize(innerWidth,innerHeight)}
            function fail(code){var e=document.getElementById('error');e.style.display='flex';
              e.textContent='Este tráiler no está disponible para reproducción integrada ('+code+'). Vuelve a la ficha para elegir otro.'}
            function onYouTubeIframeAPIReady(){p=new YT.Player('video',{width:'100%%',height:'100%%',videoId:'%s',
              playerVars:{autoplay:1,playsinline:1,rel:0,fs:0,controls:0,origin:'https://com.xupertv.plus.tv'},
              events:{onReady:function(e){resize();e.target.playVideo()},onError:function(e){fail(e.data)}}})}
            function toggle(){if(p&&p.getPlayerState){p.getPlayerState()===1?p.pauseVideo():p.playVideo()}}
            function seek(s){if(p&&p.getCurrentTime)p.seekTo(Math.max(0,p.getCurrentTime()+s),true)}
            addEventListener('resize',resize);var api=document.createElement('script');
            api.src='https://www.youtube.com/iframe_api';api.onerror=function(){fail('conexión')};document.head.appendChild(api);
            </script></body></html>
            """.replace("%%", "%").replace("%s", id);
    }
}
