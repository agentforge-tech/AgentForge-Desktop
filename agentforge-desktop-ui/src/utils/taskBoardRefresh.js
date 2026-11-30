/**
 * 任务看板即时刷新调度器（无 Vue 依赖，便于复用与单测）。
 *
 * 背景：看板数据本身有常驻轮询（打开 5s / 关闭 15s），但提交、停止、审批等
 * 动作或 interrupt 事件发生后，角标若只等轮询，最多会有 15s 的滞后。
 * 这里把"动作/事件触发的刷新"统一收敛到一个可合并的调度器：
 * 同一批操作在 delay 窗口内的多次请求只真正拉一次，避免请求风暴。
 *
 * @param {Function} refresh 真正执行刷新的函数，返回 Promise
 * @param {{delay?: number}} [options] delay 合并窗口，默认 400ms
 * @returns {{schedule: Function, cancel: Function}}
 */
export function createBoardRefreshScheduler(refresh, { delay = 400 } = {}) {
  let timer = null
  let pending = false

  const flush = async () => {
    timer = null
    if (!pending) return
    pending = false
    try {
      await refresh()
    } catch (_error) {
      // 即时刷新失败不影响业务：角标仍由常驻轮询兜底
    }
  }

  return {
    /** 请求一次即时刷新；窗口内的重复请求合并成一次。 */
    schedule() {
      pending = true
      if (timer) clearTimeout(timer)
      timer = setTimeout(flush, delay)
    },
    /** 取消尚未执行的刷新（页面销毁时调用）。 */
    cancel() {
      pending = false
      if (timer) clearTimeout(timer)
      timer = null
    }
  }
}
