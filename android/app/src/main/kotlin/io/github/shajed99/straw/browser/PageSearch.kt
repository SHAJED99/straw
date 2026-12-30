package io.github.shajed99.straw.browser

import org.json.JSONArray

/**
 * Looks inside the loaded page for video addresses: embedded players, structured data, share tags
 * and links written in the page's code. Reads only; nothing on the page changes.
 */
internal object PageSearch {
    const val SCRIPT = """
        (() => {
          const files = new Set(), players = new Set();
          const full = u => { try { return new URL(u, document.baseURI).href; } catch (e) { return ''; } };
          const isFile = u => /\.(?:m3u8|mpd|mp4|webm)(?:[?#]|$)/i.test(u);
          const add = (set, raw) => {
            const u = typeof raw === 'string' && raw ? full(raw) : '';
            if (u.startsWith('https:') && u.length <= 8192) set.add(u);
          };
          const either = u => add(typeof u === 'string' && isFile(u) ? files : players, u);
          const noise = /doubleclick|googlesyndication|googletagmanager|recaptcha|hcaptcha|disqus|\/ads?[\/.?]/i;
          for (const f of Array.from(document.querySelectorAll('iframe')).slice(0, 60)) {
            const src = f.getAttribute('src') || f.dataset.src || f.dataset.lazySrc || '';
            const box = f.getBoundingClientRect();
            if (!src || noise.test(src) || (box.width && box.width * box.height < 20000)) continue;
            if (f.allowFullscreen || /fullscreen/.test(f.allow || '') || /embed|player|video/i.test(src)) add(players, src);
          }
          let nodes = 0;
          const walk = (o, depth) => {
            if (!o || typeof o !== 'object' || depth > 8 || ++nodes > 4000) return;
            if ([].concat(o['@type'] || []).some(t => /VideoObject$/.test(t))) {
              if (typeof o.contentUrl === 'string' && isFile(o.contentUrl)) add(files, o.contentUrl);
              add(players, o.embedUrl);
            }
            for (const k in o) walk(o[k], depth + 1);
          };
          document.querySelectorAll('script[type="application/ld+json"]').forEach(s => {
            try { walk(JSON.parse(s.textContent), 0); } catch (e) {}
          });
          document.querySelectorAll('meta[property^="og:video"],meta[name^="twitter:player"],meta[property^="twitter:player"]')
            .forEach(m => {
              const name = m.getAttribute('property') || m.getAttribute('name');
              if (/^(og:video(:url|:secure_url)?|twitter:player(:stream)?)$/.test(name)) either(m.content);
            });
          const html = document.documentElement.innerHTML.slice(0, 3000000)
            .replace(/\\u002[fF]/g, '/').replace(/\\\//g, '/').replace(/\\u0026/g, '&').replace(/&amp;/g, '&')
            .replace(/&(?:quot|#34|#39|apos|lt|gt);/g, '"');
          const link = /https:\/\/[^\s"'<>\\()]{4,1500}?\.(?:m3u8|mpd|mp4|webm)(?:\?[^\s"'<>\\()]{0,3000})?(?![\w.-])/gi;
          for (let m, i = 0; i < 60 && (m = link.exec(html)); i++) add(files, m[0]);
          return [Array.from(files).slice(0, 24), Array.from(players).slice(0, 6)];
        })()
    """

    /** Files first, then players. Addresses Straw may not use are left out. */
    fun read(json: String?): List<BrowserSource> {
        val data = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        fun list(i: Int) = data.optJSONArray(i)?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
        return (list(0).mapNotNull { BrowserSource.detect(it) } + list(1).mapNotNull { BrowserSource.player(it) })
            .distinctBy { it.url }
    }
}
