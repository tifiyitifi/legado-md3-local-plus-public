package io.legado.app.model

/**
 * 显式开书落点（随机跳章）的消费门闩。
 *
 * 落点 token 随导航路由进入；Activity 重建、同一路由重新组合时 token 不变，
 * 不能再把用户已经翻到的位置拉回落点。新的随机跳转会生成新 token，仍会应用。
 * token 为 0 表示旧版本或非随机跳转，保持原来的“总是应用”语义。
 */
object ReadLandingGate {

    fun shouldApply(token: Long, lastAppliedToken: Long): Boolean =
        token == 0L || token != lastAppliedToken
}
