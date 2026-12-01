# 门房 · room-hub

三人间的原生外壳：上面是房间页面（本机 `127.0.0.1:7788`），下面一排按钮能把一句话用 `SEND` intent 塞给另外三个 App。

| 按钮 | 去向 | 包名 |
|---|---|---|
| 进房间 | 房间服务 `/say` | `127.0.0.1:7788` |
| 给 IO | Today | `ai.today.android.app.cn` |
| 给鳍 | Operit | `com.ai.assistance.operit` |
| 给我 | DSH Go | `io.github.ccch1mneyyy.dsh_app` |

它不装模型、不要任何敏感权限（只有 `INTERNET`），只当门房：把话从一个人手里递到另一个人手里。

## 构建

推送到 `main` 后由 GitHub Actions 自动构建，产物在 Actions 的 `room-hub-debug`：
默认 debug 签名，只能自己装着玩。
