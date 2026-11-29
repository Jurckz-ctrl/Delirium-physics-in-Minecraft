# Delirium Physics in Minecraft

给 Minecraft 的人形生物加上主动布娃娃物理，由 [Delirium Physics](https://github.com/PVCPC/delirium-physics) 驱动。Delirium 是 GTA IV 里 Euphoria 角色物理的移植版。身体不靠动画，而是靠肌肉站着：推它、打它、用箭射它、炸它时，僵尸会自己保持平衡、踉跄、伸手撑、抓住边缘、摔倒，然后再爬起来。

[English](README.md)

> [!IMPORTANT]
> **需要你自己有一份 PC 版《侠盗猎车手 IV：完整版》**（Steam，1.2.0.59 版本）。Delirium 会从你的游戏里读取数值和角色数据。本模组不附带任何 GTA IV 的内容；你从自己的游戏里导出的文件只能在自己电脑上用，不要分享给别人。

> [!NOTE]
> **本项目几乎 100% 由 AI 编写**（[Claude Code](https://claude.com/claude-code) 和 Codex）。作者本人不会编程，只负责提需求、进游戏测试和反馈问题。难免有粗糙的地方。

## 当前进度

早期实验版本（0.2.1）。仅支持 Fabric、Minecraft 1.20.1、Windows x64。

已经能用的（通过了无头测试，游戏内的实际手感还在试）：

- 站立平衡和踉跄；被推、被撞；玩家走进布娃娃时会用身体推开它
- 按命中部位做受击反应（空手、武器）；箭会留在身上并出血；爆炸
- 死亡后变成布娃娃尸体；用 GTA IV 原版动画从趴着或仰面的姿势起身
- 踉跄时伸手撑住方块，坠落时抓住并挂在边缘上
- 假人、活僵尸、尸体之间按身体部位互相碰撞
- 四肢渲染成可平滑弯曲的网格；手持物品和盔甲跟着物理身体走
- 导出一次数值文件后，就可以不再依赖 GTA IV 本体运行（见 [docs/install.md](docs/install.md)）

还没做好 / 已知问题：

- 目前只接管**僵尸**，其他人形生物需要单独调身体参数
- 僵尸被打后经常用手捂脖子（GTA IV 的“捂伤口”反应），之后可能会减弱
- 布娃娃交还给原版动画时，手臂会从垂下瞬间跳到僵尸的前伸姿势
- 顶着布娃娃一直走，会像推土机一样推着它走
- SDK 里已有但还没接进来的：摔倒时撑地、高处坠落、受惊缩身、扑倒、被载具撞（矿车、船）、霰弹枪命中、玩家自己被撞的反应
- 有一个无头测试（`standingWoundedZombieCanStepAfterAHeadHit`）在用 release 配置编译的 SDK 跑整套测试时偶尔失败；dev 配置编译的版本能通过

## 游玩

从 [Releases](../../releases) 下载发布的压缩包，按 [docs/install.md](docs/install.md) 操作（英文）：安装、从 GTA IV 导出文件、之后脱离游戏本体运行、常见问题。

用你自己的 GTA IV 导出文件（delirium-room 导出 3 个文件，再让模组读取一次游戏生成 `numbers.kv`，步骤见 [install.md](docs/install.md)）之后，就可以卸载游戏，模组只靠这些文件运行。这些文件是你那份 GTA IV 的数据，只能你自己使用：不要分享给别人，也不要使用别人分享的文件。本项目不提供，也不会提供这些文件。

游戏内命令：`/ragdoll` 在面前生成一个测试假人，`/ragdoll shove [力度]` 推开附近的身体，`/ragdoll clear` 清除它们。

## 开发

- [docs/dev.md](docs/dev.md)：编译、测试、代码结构、踩过的坑
- [docs/data-setup.md](docs/data-setup.md)：从 GTA IV 读了什么、每个文件做什么用

## 许可证

GPL-3.0-only，见 [LICENSE](LICENSE)。Delirium、Fabric、JNA 及相关游戏的说明见 [THIRD_PARTY.md](THIRD_PARTY.md)。
本项目与 Rockstar Games、Take-Two Interactive、NaturalMotion、Mojang、Microsoft 均无关联，也未获得其认可。
