# Changelog / 更新记录

## Forge development updates after v0.3.2

These changes are available on `main` for Minecraft 1.20.1 Forge. The published v0.3.2 download contains the earlier build. Use matching development builds on the server and its modded clients.

### Gameplay and physics

- Expanded the shared humanoid rig to husks, drowned, strays, wither skeletons, zombified piglins, pillagers, vindicators, and evokers. Piglins and piglin brutes are also supported. Mob-specific proportions, skin layers, and corpse appearances are retained. Drowned use vanilla swimming between physical reactions.
- Melee by players and mobs targets physical limbs on active ragdolls. Exposed limbs outside the old upright box can be hit within reach and in line of sight. In singleplayer, arrow prediction no longer suppresses server-side hits on standing or fallen bodies. Crossbow fireworks trigger the release pose when they spawn.
- Experimental animated locomotion is available in settings and defaults to off. It synchronizes gait and body yaw, improves walk and run cadence, arm swing and knee bends, and hands off to physics on impact. Unarmed zombies reach with both arms under physical control in close combat. The turning setting offers physical stepping or coordinated body rotation, with coordinated rotation as the default. Sharp turns wait until the body faces the route before accelerating.
- Stair steps and low corpse crossings use foot contact feedback. Ice has less grip and slime blocks have more bounce. Resting corpses pause physics and wake on impact or when their surroundings change. Corpses and fallen mobs can float, and a hit on a stationary floating mob preserves buoyancy.

### Blood, dismemberment, and persistence

- Added impact wounds, brief bleeding, and separate settings for blood on bodies, armour, and the ground. Nearby splashes onto other mobs are optional and off by default.
- The default detailed blood style and the optional vanilla-style pixel mode both let blood cross the waist onto the legs on Steve-proportioned models. New stains layer over existing ones. Pixel stains spread quickly at first and slow down. About 30% leave no trail, and most others run 2–4 pixels down the body in world space.
- Restored dark-red impact mist with Off, Normal, and Subtle settings. Normal is the default. Blood droplets and fresh ground stains use world lighting from the first frame.
- Dismemberment can be Off, Explosions only, or On, with Off as the default. Explosions include TNT and supported TACZ rockets and grenades. On also allows sword and axe cuts. New cuts require a compatible native library. Existing severed parts persist in all modes.
- Forge corpses save their pose, appearance, equipment, severed parts, and remaining lifetime across chunk unloads and world restarts. Failed restores preserve the saved snapshot. Native upgrades validate the rollback copy before replacing the DLL.

In-game testing has focused on regular zombies and skeletons. Other supported mobs have had limited in-game testing and their ragdoll support is experimental. Automated checks cover selected cases, including body takeover and corpse reload, buoyancy after an arrow hit, and stair and corpse crossings.

## Forge v0.3.2 之后的开发版更新

这些改动已进入 Minecraft 1.20.1 Forge 的 `main`。GitHub 上的 v0.3.2 下载包是此前的构建。使用开发版联机时，请让服务器和装有本模组的客户端使用匹配的构建。

### 生物、战斗与物理

- 通用人型骨架扩展到尸壳、溺尸、流浪者、凋零骷髅、僵尸猪灵、掠夺者、卫道士和唤魔者。猪灵及猪灵蛮兵也已支持。保留各生物的体型、皮肤外层和尸体外观。溺尸平时沿用原版游泳，受击时可以进入物理反应。
- 玩家和生物的近战按布娃娃的实际肢体判定。只要在攻击范围内且没有遮挡，伸出旧直立碰撞框的肢体也能打中。修复单人模式下弓箭穿过站立或倒地布娃娃的问题。弩发射烟花时也会触发释放动作。
- 「实验性动画行走」可在设置中开启，默认关闭。新版同步步态与身体朝向，改进走跑步频、摆臂与屈膝，受击时切入物理。空手僵尸近距离会用物理双臂伸向目标。「转体方式」可选物理迈步或整体旋转，默认整体旋转。急转和掉头时会先朝向路线再加速。
- 上台阶、跨低矮尸体时参考脚部接触反馈。冰面更滑，黏液块回弹更强。静止尸体会暂停物理步进，遇到受击、碰撞或支撑变化时可唤醒。尸体和倒地生物可以漂浮，也修复了静止漂浮的生物受击后突然失去浮力的问题。

### 伤口、血迹与存档

- 命中部位会留下伤口并短暂流血。身体血迹、护甲血迹、地面血迹和伤口贴图可分别开关。溅到周围其他生物的效果默认关闭。
- 血迹可在默认高清风格和原版像素风格之间切换。史蒂夫比例模型上的两种血迹都能从躯干跨过腰线流到腿上。新旧血迹可以叠加。像素血先快后慢地扩散，约 30% 不下流，其余大多沿世界重力方向在体表延伸 2–4 个像素。
- 恢复受击时的暗红血雾，菜单有关闭、普通、轻淡三档，默认普通。血滴和新鲜地面血迹从出现的第一帧起就受环境光照影响。
- 断肢可设为关闭、仅爆炸或开启，默认关闭。爆炸模式支持原版 TNT 和受支持的 TACZ 火箭弹、榴弹。开启档也允许剑和斧造成断肢。产生新断肢需要配套的原生库，已有断肢会随存档恢复。
- Forge 尸体跨区块卸载和世界重启时保存姿态、外观、装备、断肢和剩余寿命。恢复失败时保留快照。更新原生库前会校验用于回退的 DLL 备份。

**实机测试主要集中在普通僵尸和骷髅。** 其他已适配生物的实机测试较少，布娃娃支持仍属实验性。已有自动化测试覆盖部分场景，包括物理接管、尸体重载、水中中箭后保持浮力，以及台阶和跨尸体。

[Full comparison / 完整提交对比](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/compare/v0.3.2...aa3ef44) · [Settings / 设置说明](docs/install.md#forge-settings)
