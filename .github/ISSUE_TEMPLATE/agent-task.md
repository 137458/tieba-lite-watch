---
name: Agent 任务切片
about: 拆解给 Agent 实现的单切片任务（Vertical Slice）
title: "[slice] "
labels: []
---

## 需求

一句话说清做什么、给谁用。

## 验收条件

- [ ] 可观察的行为结果（不是"代码写完了"）

## 架构约束

硬约束全文见 `ENGINEERING.md`，按需增删；禁令式书写，Agent 对否定式约束遵守更好。

- [ ] 不新增第二套同义状态（状态归属见 ENGINEERING.md「State」）
- [ ] 不在 UI 层直调网络，不绕过 TiebaClient
- [ ] 不改协议字段表（TiebaProto/ProtoWire）；确需触碰先声明并经人确认
- [ ] 旧实现迁移完成后同一提交删除
- [ ] CancellationException 重抛，不吞异常

## 测试要求

- [ ] 新逻辑先写测试，边界清单见 ENGINEERING.md「测试」节
- [ ] `./gradlew testDebugUnitTest` 全绿

## 完成汇报

改了什么 / 为什么 / 怎么验证的 / 是否触碰硬约束。
