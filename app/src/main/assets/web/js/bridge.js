/* BiliHost JS Bridge 封装：Promise 化请求 + 原生回调 + 返回键注册 */
(function (global) {
  'use strict';

  var pending = new Map();
  var seq = 0;
  var backHandlers = [];
  var errorHandler = null;

  function call(action, payload) {
    return new Promise(function (resolve, reject) {
      var host = global.BiliHost;
      if (!host || typeof host.request !== 'function') {
        reject(new Error('原生桥不可用'));
        return;
      }
      var id = 'r' + (++seq);
      pending.set(id, { resolve: resolve, reject: reject });
      try {
        host.request(id, action, JSON.stringify(payload || {}));
      } catch (err) {
        pending.delete(id);
        reject(err);
      }
    });
  }

  function settle(requestId, ok, value) {
    var job = pending.get(requestId);
    if (!job) {
      return;
    }
    pending.delete(requestId);
    if (ok) {
      job.resolve(value);
    } else {
      job.reject(new Error(String(value || '请求失败')));
    }
  }

  function notifyError(message) {
    if (typeof errorHandler !== 'function') {
      return;
    }
    try {
      errorHandler(message);
    } catch (err) {
      /* 监听器自身异常不影响 Bridge */
    }
  }

  global.BiliAppReceive = function (requestId, jsonString) {
    var data;
    try {
      data = jsonString ? JSON.parse(jsonString) : null;
    } catch (err) {
      settle(requestId, false, '数据解析失败');
      notifyError('数据解析失败');
      return;
    }
    settle(requestId, true, data);
  };

  global.BiliAppError = function (requestId, message) {
    var text = String(message || '请求失败');
    settle(requestId, false, text);
    notifyError(text);
  };

  global.BiliHandleBack = function () {
    for (var i = backHandlers.length - 1; i >= 0; i -= 1) {
      var handled = false;
      try {
        handled = backHandlers[i]() === true;
      } catch (err) {
        handled = false;
      }
      if (handled) {
        return true;
      }
    }
    return false;
  };

  global.BiliBridge = {
    call: call,
    onError: function (handler) {
      errorHandler = typeof handler === 'function' ? handler : null;
    },
    onBack: function (handler) {
      if (typeof handler === 'function') {
        backHandlers.push(handler);
      }
    }
  };
})(window);
