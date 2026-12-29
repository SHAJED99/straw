package io.github.shajed99.straw.browser

/** Resolve overlays in the document that owns the player, including same-origin frames. */
internal fun mediaProbe(pressed: Boolean, px: Float, py: Float): String =
    """
        (() => {
          const docs = [document, ...Array.from(document.querySelectorAll('iframe')).slice(0,8)
            .map(f=>f.contentDocument).filter(Boolean)];
          const videos = docs.flatMap(d=>Array.from(d.querySelectorAll('video')).slice(0,32));
          let target = null;
          if ($pressed) {
            let x = $px * visualViewport.width, y = $py * visualViewport.height;
            let el = document.elementFromPoint(x,y);
            if (el?.contentDocument) {
              const rect = el.getBoundingClientRect();
              x -= rect.left;
              y -= rect.top;
              el = el.contentDocument.elementFromPoint(x,y);
            }
            target = el?.closest('video');
            if (!target && el?.ownerDocument) {
              const matches = videos.filter(v=>{
                const r=v.getBoundingClientRect();
                return v.ownerDocument===el.ownerDocument && x>=r.left && x<=r.right && y>=r.top && y<=r.bottom;
              });
              if (matches.length===1) target=matches[0];
            }
            if (!target && el?.tagName!=='IFRAME') return ['miss'];
          }
          const playing = videos.filter(v=>!v.paused && !v.ended);
          if (!target && videos.length === 1) target = videos[0];
          if (!target && !$pressed && playing.length === 1) target = playing[0];
          const selection = target ? [target] : videos;
          if (target?.mediaKeys) return ['protected'];
          const links = selection.filter(v=>!v.mediaKeys).flatMap(v=>[v.currentSrc,v.src,
             ...Array.from(v.querySelectorAll('source')).slice(0,32).map(s=>s.src)]);
          const secs = target && Number.isFinite(target.duration) ? Math.round(target.duration) : 0;
          const kind = !target ? 'all' : target.currentSrc.startsWith('blob:') ? 'blob' : 'target';
          return [kind,secs,videos.length,...links.filter(Boolean).slice(0,32).map(s=>s.slice(0,8193))];
        })()
    """
