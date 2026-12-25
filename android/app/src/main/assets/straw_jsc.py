# Straw (GPL-3.0-or-later): solve YouTube's JS challenges in Android's V8 sandbox (SDD D-10).
# yt-dlp POSTs the solver script to JsChallengeBridge on 127.0.0.1; the reply is what it printed.
# Older yt-dlp versions without the JS challenge API load this file and register nothing.
import urllib.request

try:
    from yt_dlp.extractor.youtube.jsc._builtin.ejs import EJSBaseJCP
    from yt_dlp.extractor.youtube.jsc.provider import (
        JsChallengeProviderError,
        register_preference,
        register_provider,
    )
    from yt_dlp.extractor.youtube.pot._provider import configuration_arg
except ImportError:
    EJSBaseJCP = None

if EJSBaseJCP is not None:

    @register_provider
    class StrawV8JCP(EJSBaseJCP):
        PROVIDER_NAME = 'strawv8'
        JS_RUNTIME_NAME = 'strawv8'
        PROVIDER_VERSION = '1.0.0'
        BUG_REPORT_LOCATION = 'https://github.com/SHAJED99/straw/issues'
        # Cache the parsed player per player URL (needs --cache-dir); yt-dlp turns this off for
        # its own runtimes because the files are large.
        _ENABLE_PREPROCESSED_PLAYER_CACHE = True

        def _cfg(self, key):
            args = self.ie.get_param('extractor_args', {}).get('youtube-strawv8', {})
            return configuration_arg(args, key, [None])[0]

        def is_available(self):
            return bool(self._cfg('port')) and self._available

        def _run_js_runtime(self, stdin):
            req = urllib.request.Request(
                f'http://127.0.0.1:{self._cfg("port")}/',
                data=stdin.encode('utf-8'),
                headers={'X-Straw-Token': self._cfg('token'), 'Content-Type': 'text/plain'},
                method='POST')
            try:
                with urllib.request.urlopen(req, timeout=60) as resp:
                    return resp.read().decode('utf-8')
            except Exception as e:
                raise JsChallengeProviderError(f'Straw V8 bridge failed: {e}') from e

    @register_preference(StrawV8JCP)
    def preference(provider, requests):
        return 1000
