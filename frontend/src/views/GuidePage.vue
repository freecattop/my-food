<script setup>
import { useRouter } from 'vue-router'
import JournalNavBar from '../components/JournalNavBar.vue'

const router = useRouter()

const guides = [
  {
    icon: 'apps-o',
    title: '多方案与分类管理',
    steps: [
      '点击首页左上角的方案胶囊，切换正在使用的菜谱本。',
      '在方案管理中创建独立菜谱本，例如家常菜谱、减脂餐单或烘焙集。',
      '进入分类管理，自由新增、重命名或删除分类。'
    ],
    tip: '系统“未分类”会始终保留，删除分类后的菜谱会自动归入这里。'
  },
  {
    icon: 'edit',
    title: '记录与编辑菜谱',
    steps: [
      '点击首页右下角“新建菜谱”，填写菜名、分类、用时和难度。',
      '从手机相册选择封面图或步骤配图，应用会自动压缩并保存在本机。',
      '添加食材与用量，按顺序写下做法，并为需要控时的步骤设置预设计时。'
    ],
    tip: '步骤至少保留一条；预设计时支持 1 秒至 24 小时。'
  },
  {
    icon: 'description-o',
    title: '粘贴文本智能识别录入',
    steps: [
      '点击首页右下角“粘贴识别”，或在新建菜谱页点击“智能文本识别录入”。',
      '直接粘贴微信、小红书或网页中的菜谱文字，系统会在本机识别菜名、食材、步骤和时间。',
      '核对自动填入的内容与步骤计时后，再保存为自己的菜谱。'
    ],
    tip: '识别只在本机完成，不会上传剪贴板内容；填入时不会修改已选分类和封面图。'
  },
  {
    icon: 'fire-o',
    title: '首次安装内置家常菜',
    steps: [
      '首次安装后，方案一会自带番茄炒蛋、红烧肉、蒜蓉西兰花、可乐鸡翅和麻婆豆腐。',
      '每道内置菜谱都已填写食材、做法及关键烹饪步骤的预设计时。',
      '点击菜谱即可查看、编辑或按自己的习惯补充内容。'
    ],
    tip: '内置菜谱与自己新建的菜谱完全相同，可以随时删除，不会自动恢复。'
  },
  {
    icon: 'search',
    title: '按菜名或食材快速检索',
    steps: [
      '在首页顶部搜索框输入关键词。',
      '系统会同时匹配当前方案内的菜谱名称与食材名称。',
      '点击首页左侧竖向分类标签，可与搜索条件叠加筛选。'
    ],
    tip: '例如先选“汤羹煲仔”，再搜索“排骨”，就能更快缩小范围。'
  },
  {
    icon: 'balance-o',
    title: '我的冰箱与余料推荐',
    steps: [
      '点击首页搜索框下方“我的冰箱”，按冷藏、冷冻或常温记录现有食材。',
      '常见食材可通过快捷标签一键录入，也能填写数量或备注。',
      '切换到“余料能做什么”，按已有食材匹配度查看菜谱与缺料。'
    ],
    tip: '菜谱详情的食材清单也会显示“已有”或“缺料”，并可复制采购清单。'
  },
  {
    icon: 'gift-o',
    title: '菜品盲盒',
    steps: [
      '点击首页“菜品盲盒”，选择 15、30、45、60 分钟内或不限时间。',
      '开启“优先冰箱现有食材”，优先抽取缺料更少的菜谱。',
      '抽取后可换一个，或直接进入做法并开始制作。'
    ],
    tip: '连续抽取会尽量避开刚刚抽到的同一道菜。'
  },
  {
    icon: 'friends-o',
    title: '聚餐配菜菜单',
    steps: [
      '点击首页“聚餐配菜”，选择用餐人数、口味风格与库存优先。',
      '系统会平衡主菜、素菜、汤羹和甜点，生成可编辑的菜单。',
      '可为单道菜换一道、移除或手动补充，并复制菜单和采购清单。'
    ],
    tip: '菜单会自动合并所有食材，并把冰箱中缺少的食材汇总为采购清单。'
  },
  {
    icon: 'clock-o',
    title: '听着做菜与多炉灶并行计时',
    steps: [
      '在菜谱详情页点击“开始制作”，进入厨房模式；开启“听着做菜”后可离线播报备料与每步做法。',
      '支持 0.85x / 1.0x / 1.2x 语速切换，也可开启“音量键翻步”，手沾油水时按侧边音量键就能切换上一步/下一步。',
      '最多支持 4 个炉灶同时倒计时，锁屏或切出应用后到点仍会逐一通知响铃提醒，并在开启语音时自动播报。'
    ],
    tip: '制作中的菜谱不可编辑或删除；结束制作会清理该菜谱的步骤计时，但会贴心保留你手动加开的独立灶台计时。'
  },
  {
    icon: 'clock-o',
    title: '首页多炉灶独立倒计时',
    steps: [
      '点击首页右上角时钟图标，可同时开启最多 4 路带备注名称的灶台倒计时（如焖饭、炖汤、焯水）。',
      '可直接选择 30 秒至 30 分钟预设，或输入 1 至 1440 分钟自定义时长。',
      '每个灶台支持独立暂停、继续或取消；到点提醒响起后可单独确认关闭，无操作满 1 分钟会自动停止。'
    ],
    tip: '首页独立倒计时与制作页多炉灶共用最多 4 路后台时钟，在任意页面都能稳定倒数。'
  },
  {
    icon: 'bar-chart-o',
    title: '下厨统计与复盘',
    steps: [
      '点击首页右上角统计图标，查看当前方案的累计下厨次数、已解锁菜谱和招牌菜。',
      '完成制作时可勾选“本次已完成烹饪”并填写一句复盘，次数和足迹会自动保存。',
      '也可在菜谱详情的“下厨档案”中手动记一次，并回看最近制作记录。'
    ],
    tip: '待重温会列出从未制作或超过 30 天未制作的菜谱，方便重新安排下厨。'
  },
  {
    icon: 'share-o',
    title: '.myrecipe 文件分享与新设备迁移',
    steps: [
      '在菜谱详情页点击“分享”，导出单道菜谱。',
      '在“数据与分享”页面分享当前方案，或生成全部方案的迁移备份。',
      '通过微信或文件管理器点击 .myrecipe 文件，预览时可为单道菜谱修改名称后再导入。'
    ],
    tip: '文件包会包含实际图片；导入永不覆盖已有菜谱，只会创建独立副本。'
  },
  {
    icon: 'scan',
    title: '纯文本二维码面对面分享',
    steps: [
      '在菜谱详情页点击“分享 -> 生成纯文本二维码”。',
      '朋友在“数据与分享”页面选择“扫描菜谱二维码”。',
      '扫码后先查看导入预览，可修改菜名并选择目标方案创建副本。'
    ],
    tip: '二维码不包含图片。文字内容较多时，请改用 .myrecipe 文件分享。'
  }
]
</script>

<template>
  <section class="page guide-page">
    <JournalNavBar title="使用指南" @back="router.back()" />

    <section class="brand-card">
      <div class="brand-icon"><van-icon name="notes-o" size="28" /></div>
      <div>
        <h1>蓝味食笺</h1>
        <p>纯本地离线私人菜谱本 · 无账号 · 无广告 · 零网络权限</p>
      </div>
      <div class="feature-badges">
        <span>100% 本地存储</span>
        <span>厨房/独立倒计时</span>
        <span>文件/扫码离线分享</span>
      </div>
    </section>

    <section class="guide-list">
      <article v-for="(guide, index) in guides" :key="guide.title" class="guide-card">
        <div class="guide-heading">
          <span class="guide-index">{{ String(index + 1).padStart(2, '0') }}</span>
          <van-icon :name="guide.icon" size="21" />
          <h2>{{ guide.title }}</h2>
        </div>
        <ol>
          <li v-for="step in guide.steps" :key="step">{{ step }}</li>
        </ol>
        <p class="guide-tip"><van-icon name="bulb-o" />{{ guide.tip }}</p>
      </article>
    </section>

    <footer class="guide-actions safe-area-bottom">
      <van-button block type="primary" @click="router.back()">我知道了，开始使用</van-button>
    </footer>
  </section>
</template>

<style scoped>
.guide-page { padding-bottom: 112px; }

.brand-card,
.guide-card {
  margin: 16px 20px;
  border: 1px solid var(--hairline-border);
  border-radius: 14px;
  background: var(--card-background);
  box-shadow: var(--card-shadow);
}

.brand-card {
  display: grid;
  grid-template-columns: 46px minmax(0, 1fr);
  gap: 12px;
  padding: 18px;
}

.brand-icon {
  display: flex;
  width: 46px;
  height: 46px;
  align-items: center;
  justify-content: center;
  border-radius: 12px;
  background: var(--brand-soft);
  color: var(--brand-color);
}

.brand-card h1 {
  margin: 1px 0 5px;
  color: var(--text-primary);
  font-family: "Songti SC", "STSong", serif;
  font-size: 21px;
  letter-spacing: 2px;
}

.brand-card p {
  margin: 0;
  color: var(--text-secondary);
  font-size: 13px;
  line-height: 1.6;
}

.feature-badges {
  display: flex;
  grid-column: 1 / -1;
  flex-wrap: wrap;
  gap: 7px;
  margin-top: 3px;
}

.feature-badges span {
  padding: 5px 8px;
  border-radius: 12px;
  background: var(--brand-soft);
  color: var(--brand-color);
  font-size: 12px;
}

.guide-list { padding-bottom: 2px; }

.guide-card { padding: 16px; }

.guide-heading {
  display: flex;
  align-items: center;
  gap: 9px;
  color: var(--brand-color);
}

.guide-index {
  display: inline-flex;
  width: 28px;
  height: 25px;
  align-items: center;
  justify-content: center;
  border-radius: 7px;
  background: var(--brand-soft);
  color: var(--brand-color);
  font-size: 12px;
  font-weight: 700;
}

.guide-heading h2 {
  margin: 0;
  color: var(--text-primary);
  font-size: 17px;
}

.guide-card ol {
  margin: 13px 0 12px;
  padding-left: 21px;
  color: var(--text-primary);
}

.guide-card li {
  margin-bottom: 8px;
  padding-left: 2px;
  font-size: 14px;
  line-height: 1.65;
}

.guide-card li:last-child { margin-bottom: 0; }

.guide-tip {
  display: flex;
  gap: 6px;
  margin: 0;
  padding: 9px 10px;
  border-radius: 9px;
  background: var(--wood-soft);
  color: #9a714c;
  font-size: 13px;
  line-height: 1.55;
}

.guide-tip .van-icon { flex: 0 0 auto; margin-top: 3px; }

.guide-actions {
  position: fixed;
  right: 0;
  bottom: 0;
  left: 0;
  z-index: 3;
  padding: 14px 20px max(20px, calc(env(safe-area-inset-bottom) + 12px));
  border-top: 1px solid var(--hairline-border);
  background: var(--card-background);
}

.guide-actions :deep(.van-button) {
  min-height: 44px;
  border-color: var(--brand-color);
  border-radius: 22px;
  background: var(--brand-color);
  color: #ffffff;
}
</style>
