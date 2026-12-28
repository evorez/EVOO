package `in`.evorez.browser.wallet

/**
 * The in-page EVM provider (EIP-1193 request + events, EIP-6963 discovery),
 * installed before page scripts run. Requests cross the EVO_WALLET bridge to
 * native code, which answers immediately for read-only calls and resolves the
 * promise later via __evoWalletResolve after the user approves in the sheet.
 * The script is shared wiring, the same shape MetaMask and Brave expose.
 */
internal object WalletProviderScript {
    val SCRIPT: String = """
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
        if (message.event === 'chainChanged') provider.chainId = message.data;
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
    isMetaMask: true,
    chainId: null,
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

  var info = {
    uuid: '7f2b9c1e-8a4d-4e5b-9c3a-1d2e3f4a5b6c',
    name: 'EVO Wallet',
    icon: 'data:image/svg+xml,%3Csvg%20xmlns%3D%27http%3A%2F%2Fwww.w3.org%2F2000%2Fsvg%27%3E%3Crect%20width%3D%27100%27%20height%3D%27100%27%20fill%3D%27%238967e8%27%2F%3E%3C%2Fsvg%3E',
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
  announce();
})();
""".trimIndent()
}
