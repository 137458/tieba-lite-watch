# 工程规范（ENGINEERING）

本文件规定状态、网络、错误、协程、协议、Agent 工作流的边界，约束人与 Agent。规则与代码冲突时以代码为准，并同步修订本文件。

## 决策三问

每个大功能动手前回答：

1. 这个状态归谁管？（按下文 State 分层）
2. 这个逻辑会不会被第二个页面复用？（会则放 model/util 层，不留在 Composable）
3. 半年后重写这一块，最希望现在留下什么？（测试 + 本文件）

## State（状态归属）

- 界面内临时状态（动画、输入框、局部滚动）：Composable `remember*`，不进 ViewModel。
- 屏幕数据状态（加载/刷新/追加）：只经 `RouteLoads`（`MainViewModel` 持有），键为路由标识（吧名 / tid / tid+pid）。禁止为同一数据源再建第二套 StateFlow。三态 `LoadState`：`Loading` / `Ready(value, refreshing, refreshError)` / `Failed`。
- 持久化（凭据、字号、表冠反转）：只走 `CredentialStore`（DataStore Preferences）。ViewModel 内用 collector 同步到 StateFlow，不缓存第二份真相。
- 账号切换：统一走 `invalidateAccount()` 作废全部 RouteLoads、取消 sign/login 任务、清滚动记忆。新增全局数据容器时必须挂进该方法，否则换号后残留旧数据。
- 分页：`currentPage` 随页面数据携带（`copy(currentPage = page)`）；追加合并 `distinctBy id` 去重并封顶（楼层 150 / 楼中楼 100），防止长贴无限膨胀。

## Network（网络）

- 唯一入口 `TiebaClient`。UI 层禁止直调网络；ViewModel 禁止拼装请求参数。
- 三类通道，新接口先归类再实现：
  - 读接口 `proto()`：tiebac.baidu.com，`cmd` 号 + `TiebaProto.encode/decode`；
  - 写接口 `signedPost()`：c.tieba.baidu.com，`SignUtils.sign` 签名；
  - 网页接口 `postJson()` + `webHeaders()`。
- 版本常量 `STABLE_VERSION`（读/网页）与 `WRITE_VERSION`（写）集中在 companion object，禁止内联散落。
- 凭据只经 `preparedCredentials()` 获取；写操作前后必须 `checkAccount()`，账号变更以 `CancellationException("Account changed")` 中断。

## Error（错误）

- 协议/HTTP 层用 `check()`/`require()` 抛出，message 带上下文（`贴吧接口错误 [$code]`、`贴吧网络错误 HTTP n`）。message 最终直出 UI，必须写人话。
- `CancellationException` 一律重抛，禁止捕获后当普通失败处理（`RouteLoads`、`signAll`、ViewModel 均遵守）。
- 批量操作中单条失败可忽略时，忽略必须带注释说明是显式业务决策（参考 `signAll`）。
- 刷新失败不清空已有数据：`Ready` 保留旧值并置 `refreshError`；只有首载失败才进 `Failed`。禁止为简化逻辑改成整页报错。
- JSON 容错统一用 `TiebaClient` 内的 `JsonObject` 扩展（`string/long/int/intAny/obj`），缺失与 null 返回零值，不重复造轮子。

## Coroutine（协程）

- scope 只有两处：`viewModelScope` 与 `RouteLoads` 内部 job。禁止 `GlobalScope` 与自建常驻 scope。
- 网络/解码必须在 `Dispatchers.IO/Default` 上执行；suspend 结果写回 StateFlow 前必须 `ensureActive()`，拒绝过期结果。
- 底层 IO 挂起用 `Call.awaitBytes()` 模式：可取消、response/body 不逃逸出回调。新增 OkHttp 调用照此模式。
- 单飞行：同一键重复 `load` 返回进行中的 Job，不重复发请求；登录/签到用独立 job 字段防重入。

## Proto（协议）

- `ProtoWire` 是唯一编解码原语，`TiebaProto` 是唯一字段表。禁止在其他层直接读写字节。
- 未知 field 一律 `skip(tag.wireType)`。服务端会持续加字段，漏掉 skip 的 when 分支会在新版本数据上直接崩溃。
- writer 零值不写出（`int`/`string` 空值自动跳过），解码侧不得假设"字段一定存在"，所有取值带默认。
- 响应根 field 1 = 错误响应：`code != 0` 直接抛。所有接口走 `responseData()` 统一检查。
- 真机探针实证的字段布局，注释写明证据（参考表情块字段注释）；未实证的猜测字段不进 `TiebaProto`。

## Agent（Agent 工作流）

- 拆 Issue 用 `.github/ISSUE_TEMPLATE/agent-task.md`：需求、验收条件、架构约束、测试要求四项不全不开工。
- Agent 可以改：单模块内实现细节、测试、注释、UI 呈现。
- Agent 不得改：协议字段表（`TiebaProto`/`ProtoWire`）、凭据与签名（`CredentialStore`/`SignUtils`）、State 分层结构、本文件全部硬约束。确需触碰时在 Issue 中声明并经人确认。
- 约束一律写成"禁止 X"的否定式，Agent 对否定式约束的遵守显著好于正面描述。
- 完成定义（缺一不算完成）：
  1. 编译通过；
  2. `./gradlew testDebugUnitTest` 全绿；
  3. 汇报四项：改了什么 / 为什么 / 怎么验证的 / 是否触碰硬约束。

## 测试

- 金字塔（比重递减）：纯函数（编解码、签名、合并去重、URL 归一）→ network 合约（awaitBytes 取消、错误码检查）→ UI 文本块渲染 → 真机验收。
- 边界清单，新增接口或字段时逐项覆盖：
  - decode(合法输入) 与 encode → decode 往返；
  - decode(errorno != 0) 抛出且带 code/message；
  - decode(截断 varint) / decode(截断 message) 抛出明确异常；
  - decode(含 unknown field) 静默跳过不崩溃；
  - hasMore 显式位优先于 current<total 回退；
  - 广告贴（field 59）过滤；
  - 分页 merge 去重与上限。
- 只测公共接口的外部行为，不测私有方法；只对网络、系统时钟、第三方服务打桩，禁止 Mock 同层协作者。

## 提交与技术债

- 开发期碎提交随意；收尾整理成语义化 Conventional Commits，feat/fix 带正文说明影响面。`git log --oneline` 要能读出项目怎么长出来的。
- 每个 Phase 收尾固定留 10~20% 时间：删死代码、统一命名、补边界测试、清"以后再重构"。
