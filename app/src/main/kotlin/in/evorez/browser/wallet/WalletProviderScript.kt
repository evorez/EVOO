package `in`.evorez.browser.wallet

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.util.Base64
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import `in`.evorez.browser.R
import java.io.ByteArrayOutputStream

/**
 * The in-page EVM provider (EIP-1193 request + events, EIP-6963 discovery),
 * installed before page scripts run. Requests cross the EVO_WALLET bridge to
 * native code, which answers immediately for read-only calls and resolves the
 * promise later via __evoWalletResolve after the user approves in the sheet.
 * The script is shared wiring, the same shape MetaMask and Brave expose.
 *
 * Identity is Evo's own: EIP-6963 announces "Evo Wallet" with the red wing
 * logo — never MetaMask's name or icon. The icon is built once from the
 * launcher artwork (drawable/evo_logo) and cached.
 */
internal object WalletProviderScript {
    private const val ICON_PLACEHOLDER = "__EVO_WALLET_ICON__"

    /** Shown only if the launcher artwork cannot be decoded (never blank). */
    private const val FALLBACK_ICON: String =
        "data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 100 100'%3E" +
            "%3Crect width='100' height='100' rx='22' fill='%23e4002b'/%3E" +
            "%3Ctext x='50' y='66' font-family='Arial' font-size='32' font-weight='bold' " +
            "fill='white' text-anchor='middle'%3Eevo%3C/text%3E%3C/svg%3E"

    @Volatile private var cachedIconDataUri: String? = null

    /** The provider script with the real Evo logo embedded as the EIP-6963 icon. */
    fun script(context: Context): String {
        val cached = cachedIconDataUri
        val icon = cached ?: synchronized(this) {
            cachedIconDataUri ?: buildIconDataUri(context).also { cachedIconDataUri = it }
        }
        return SCRIPT_TEMPLATE.replace(ICON_PLACEHOLDER, icon)
    }

    private fun buildIconDataUri(context: Context): String = try {
        val source = BitmapFactory.decodeResource(context.resources, R.drawable.evo_logo)
            ?: return FALLBACK_ICON
        val targetWidth = 256
        val scaledHeight = (source.height * targetWidth / source.width).coerceAtLeast(1)
        val scaled = source.scale(targetWidth, scaledHeight)
        if (scaled !== source) source.recycle()
        val square = createBitmap(targetWidth, targetWidth, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(square)
        canvas.drawBitmap(scaled, 0f, ((targetWidth - scaledHeight) / 2).toFloat(), null)
        val out = ByteArrayOutputStream()
        square.compress(Bitmap.CompressFormat.PNG, 100, out)
        square.recycle()
        scaled.recycle()
        "data:image/png;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    } catch (e: Exception) {
        FALLBACK_ICON
    }

    val SCRIPT_TEMPLATE: String = """
(function () {
  if (window.__evoWalletInstalled || typeof window.EVO_WALLET === 'undefined') return;
  window.__evoWalletInstalled = true;
  var pending = {};
  var listeners = {};
  var seq = 0;

  function emit(event, data) {
    var list = (listeners[event] || []).slice();
    for (var i = 0; i < list.length; i++) {
      try { list[i](data); } catch (e) {}
    }
  }
  function resolve(id, value) {
    var entry = pending[id];
    if (!entry) return;
    delete pending[id];
    entry.resolve(value);
  }
  function reject(id, code, message) {
    var entry = pending[id];
    if (!entry) return;
    delete pending[id];
    var error = new Error(message || 'Wallet request failed');
    error.code = (typeof code === 'number') ? code : -32603;
    entry.reject(error);
  }
  window.__evoWalletResolve = function (payload) {
    try {
      var message = JSON.parse(payload);
      if (!message || !message.id) return;
      if (message.error) reject(message.id, message.error.code, message.error.message);
      else resolve(message.id, (typeof message.result === 'undefined') ? null : message.result);
    } catch (e) {}
  };
  window.__evoWalletEvent = function (payload) {
    try {
      var message = JSON.parse(payload);
      if (message && message.event) {
        if (message.event === 'chainChanged') {
          provider.chainId = message.data;
          try { provider.networkVersion = String(parseInt(message.data, 16)); } catch (e) {}
        }
        if (message.event === 'accountsChanged') {
          provider.selectedAddress =
            (message.data && message.data[0]) ? message.data[0] : null;
        }
        emit(message.event, message.data);
      }
    } catch (e) {}
  };

  function request(args) {
    return new Promise(function (res, rej) {
      if (!args || typeof args.method !== 'string') {
        var bad = new Error('Invalid request arguments');
        bad.code = -32602;
        rej(bad);
        return;
      }
      seq += 1;
      var id = 'evo' + seq + '_' + Date.now();
      pending[id] = { resolve: res, reject: rej };
      try {
        var raw = window.EVO_WALLET.post(JSON.stringify({
          id: id,
          method: args.method,
          params: (typeof args.params === 'undefined') ? [] : args.params
        }));
        if (raw && raw.charAt(0) === '{') {
          var message = JSON.parse(raw);
          if (message && message.id === id && !message.pending) {
            if (message.error) reject(id, message.error.code, message.error.message);
            else resolve(id, (typeof message.result === 'undefined') ? null : message.result);
          }
        }
      } catch (e) {
        delete pending[id];
        rej(e);
      }
    });
  }

  var provider = {
    isMetaMask: false,
    chainId: null,
    networkVersion: null,
    selectedAddress: null,
    isEvoWallet: true,
    request: request,
    on: function (event, handler) {
      if (typeof handler === 'function') {
        (listeners[event] = listeners[event] || []).push(handler);
      }
      return provider;
    },
    once: function (event, handler) {
      var wrap = function (data) {
        provider.removeListener(event, wrap);
        handler(data);
      };
      return provider.on(event, wrap);
    },
    removeListener: function (event, handler) {
      var list = listeners[event] || [];
      var index = list.indexOf(handler);
      if (index >= 0) list.splice(index, 1);
      return provider;
    },
    enable: function () { return request({ method: 'eth_requestAccounts' }); },
    send: function (first, second) {
      if (typeof first === 'string') return request({ method: first, params: second });
      return request(first || {});
    },
    sendAsync: function (payload, callback) {
      request(payload || {}).then(
        function (result) { callback(null, { id: payload && payload.id, jsonrpc: '2.0', result: result }); },
        function (error) { callback(error); }
      );
    }
  };

  if (!window.ethereum) window.ethereum = provider;
  window.__evoWalletProvider = provider;

  // Many dApps read the legacy properties (window.ethereum.chainId /
  // networkVersion) instead of asking over RPC, and show "Unknown
  // network" / an undefined currency when they are null. Fill those from
  // the synchronous bridge before announcing the provider. selectedAddress
  // is deliberately NOT synced here: it stays null until an
  // accountsChanged broadcast (connect / account switch), which native
  // code only sends to approved origins while unlocked — an unauthorized
  // or locked origin can never observe an address in the property.
  function syncState() {
    try {
      var rawChain = window.EVO_WALLET.post(JSON.stringify({
        id: 'evo_init_chain', method: 'eth_chainId', params: []
      }));
      var chain = JSON.parse(rawChain);
      if (chain && chain.result) {
        provider.chainId = chain.result;
        provider.networkVersion = String(parseInt(chain.result, 16));
      }
    } catch (e) {}
  }

  // EIP-6963 identity is per provider session: a fresh UUIDv4 for every
  // page install, never a constant shared across installs or devices.
  function sessionUuid() {
    try {
      if (window.crypto && window.crypto.randomUUID) return window.crypto.randomUUID();
    } catch (e) {}
    var seed = Date.now();
    return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, function (c) {
      var r = (seed + Math.random() * 16) % 16 | 0;
      seed = Math.floor(seed / 16);
      return (c === 'x' ? r : (r & 0x3 | 0x8)).toString(16);
    });
  }

  var info = {
    uuid: sessionUuid(),
    name: 'Evo Wallet',
    icon: '__EVO_WALLET_ICON__',
    rdns: 'in.evorez.browser'
  };
  function announce() {
    try {
      window.dispatchEvent(new CustomEvent('eip6963:announceProvider', {
        detail: Object.freeze({ info: Object.freeze(info), provider: provider })
      }));
    } catch (e) {}
  }
  window.addEventListener('eip6963:requestProvider', announce);
  syncState();
  announce();
})();
""".trimIndent()
}
