<script setup>
import { computed, onMounted, ref } from 'vue'
import { showFailToast } from 'vant'
import { useRouter } from 'vue-router'
import { useAppStore } from '../stores/app'
import { getRecipeCoverUrl } from '../utils/illustrations'
import JournalNavBar from '../components/JournalNavBar.vue'
import CatEmptyState from '../components/CatEmptyState.vue'

const router = useRouter()
const store = useAppStore()
const loading = ref(true)
const stats = ref(null)

const cookedRatio = computed(() => {
  const total = Number(stats.value?.totalRecipeCount || 0)
  if (!total) return 0
  return Math.min(100, Math.round(Number(stats.value?.cookedRecipeCount || 0) / total * 100))
})

const cookedPercent = computed(() => `${cookedRatio.value}%`)

const ringCircumference = 2 * Math.PI * 26
const ringOffset = computed(() => ringCircumference * (1 - cookedRatio.value / 100))

const topRecipeName = computed(() => stats.value?.topRecipes?.[0]?.title || '尚未解锁')

function formatDate(value) {
  const date = new Date(Number(value || 0))
  if (Number.isNaN(date.getTime())) return '日期未知'
  return date.toLocaleString('zh-CN', { month: 'numeric', day: 'numeric', hour: '2-digit', minute: '2-digit' })
}

function revisitDescription(recipe) {
  if (!Number(recipe.cookCount || 0)) return '还没做过，找个时间试试吧'
  return `上次制作：${formatDate(recipe.lastCookedAt)}`
}

async function load() {
  loading.value = true
  try {
    if (!store.state.initialized) await store.refresh()
    stats.value = await store.getCookingStats()
  } catch (error) {
    showFailToast(error.message || '加载下厨统计失败')
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<template>
  <section class="page cooking-stats-page">
    <JournalNavBar title="下厨统计与复盘" @back="router.back()" />
    <van-loading v-if="loading" class="page-loading" vertical>正在整理下厨档案</van-loading>
    <template v-else>
      <section class="stats-card overview-card washi-tape">
        <div class="section-heading"><van-icon name="bar-chart-o" size="20" /><h2>厨房成就手账</h2></div>
        <div class="overview-layout">
          <div class="ring-box">
            <svg class="progress-ring" viewBox="0 0 68 68" aria-hidden="true">
              <circle class="ring-track" cx="34" cy="34" r="26" />
              <circle
                class="ring-value"
                cx="34"
                cy="34"
                r="26"
                :stroke-dasharray="ringCircumference"
                :stroke-dashoffset="ringOffset"
              />
            </svg>
            <div class="ring-center">
              <strong>{{ cookedPercent }}</strong>
              <small>已解锁</small>
            </div>
          </div>

          <div class="overview-tiles">
            <div class="stat-tile">
              <strong>{{ stats?.totalCookCount || 0 }}</strong>
              <span>累计下厨次数</span>
            </div>
            <div class="stat-tile">
              <strong class="top-name">{{ topRecipeName }}</strong>
              <span>最常做招牌菜</span>
            </div>
          </div>
        </div>
      </section>

      <section class="stats-card">
        <div class="section-heading"><van-icon name="fire-o" size="20" /><h2>拿手菜 Top 5</h2></div>
        <div v-if="stats?.topRecipes?.length" class="rank-list">
          <button
            v-for="(item, index) in stats.topRecipes"
            :key="item.id"
            type="button"
            @click="router.push(`/recipe/${item.id}`)"
          >
            <span class="rank-medal" :class="`medal-${index + 1}`">
              <template v-if="index < 3">
                <svg viewBox="0 0 20 20" fill="none" aria-hidden="true">
                  <ellipse cx="10" cy="12.8" rx="4.2" ry="3.3" fill="currentColor" />
                  <circle cx="5.2" cy="8.2" r="1.7" fill="currentColor" />
                  <circle cx="8.4" cy="5.8" r="1.7" fill="currentColor" />
                  <circle cx="11.9" cy="5.8" r="1.7" fill="currentColor" />
                  <circle cx="15" cy="8.2" r="1.7" fill="currentColor" />
                </svg>
              </template>
              <template v-else>{{ String(index + 1).padStart(2, '0') }}</template>
            </span>
            <img class="stat-dish-thumb" :src="getRecipeCoverUrl(item)" :alt="item.title">
            <strong>{{ item.title }}</strong>
            <em>做过 {{ item.cookCount }} 次</em>
            <van-icon name="arrow" />
          </button>
        </div>
        <p v-else class="empty-copy">完成一次制作后，这里会记录你的招牌菜。</p>
      </section>

      <section class="stats-card">
        <div class="section-heading"><van-icon name="replay" size="20" /><h2>待重温菜谱</h2></div>
        <div v-if="stats?.revisitRecipes?.length" class="revisit-list">
          <button
            v-for="item in stats.revisitRecipes"
            :key="item.id"
            type="button"
            @click="router.push(`/recipe/${item.id}`)"
          >
            <img class="stat-dish-thumb" :src="getRecipeCoverUrl(item)" :alt="item.title">
            <div class="revisit-copy">
              <span>{{ item.title }}</span>
              <small>{{ revisitDescription(item) }}</small>
            </div>
            <van-icon name="arrow" />
          </button>
        </div>
        <p v-else class="empty-copy">所有菜谱最近都有下厨记录。</p>
      </section>

      <section class="stats-card recent-card">
        <div class="section-heading"><van-icon name="notes-o" size="20" /><h2>近期下厨足迹</h2></div>
        <div v-if="stats?.recentLogs?.length" class="timeline">
          <article v-for="log in stats.recentLogs" :key="log.id" @click="router.push(`/recipe/${log.recipeId}`)">
            <span></span>
            <div class="timeline-diary">
              <div class="timeline-head">
                <strong>{{ log.recipeTitle }}</strong>
                <time>{{ formatDate(log.cookedAt) }}</time>
              </div>
              <p>{{ log.reviewNote || '完成一次用心烹饪' }}</p>
            </div>
          </article>
        </div>
        <CatEmptyState
          v-else
          compact
          title="还没有下厨足迹"
          description="挑一道想吃的菜开始制作，小猫会帮你把每次进步记下来"
        />
      </section>
    </template>
  </section>
</template>

<style scoped>
.cooking-stats-page {
  padding-bottom: 36px;
}

.stats-card {
  margin: 16px 18px;
  padding: 18px;
  border: 1.5px solid var(--hairline-border);
  border-radius: 18px;
  background: var(--card-background);
  box-shadow: var(--card-shadow);
}

.section-heading {
  display: flex;
  align-items: center;
  gap: 8px;
  color: var(--brand-color);
}

.section-heading h2 {
  margin: 0;
  color: var(--text-primary);
  font-size: 16.5px;
  font-weight: 700;
}

.overview-layout {
  display: flex;
  align-items: center;
  gap: 14px;
  margin-top: 16px;
}

.ring-box {
  position: relative;
  display: flex;
  width: 90px;
  height: 90px;
  flex-shrink: 0;
  align-items: center;
  justify-content: center;
  border-radius: 16px;
  background: var(--card-warm);
}

.progress-ring {
  width: 74px;
  height: 74px;
  transform: rotate(-90deg);
}

.ring-track {
  fill: none;
  stroke: #efd8bd;
  stroke-width: 7;
}

.ring-value {
  fill: none;
  stroke: #dc8e4a;
  stroke-width: 7;
  stroke-linecap: round;
  transition: stroke-dashoffset 0.45s ease;
}

.ring-center {
  position: absolute;
  display: flex;
  flex-direction: column;
  align-items: center;
  line-height: 1.1;
}

.ring-center strong {
  color: var(--text-primary);
  font-size: 15px;
  font-weight: 800;
}

.ring-center small {
  margin-top: 2px;
  color: var(--text-secondary);
  font-size: 10px;
}

.overview-tiles {
  display: grid;
  min-width: 0;
  flex: 1;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
}

.stat-tile {
  min-width: 0;
  padding: 13px 8px;
  border-radius: 14px;
  background: var(--brand-soft);
  text-align: center;
}

.stat-tile strong {
  display: block;
  overflow: hidden;
  color: var(--text-primary);
  font-size: 21px;
  font-weight: 800;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.stat-tile .top-name {
  font-size: 13.5px;
  line-height: 25px;
}

.stat-tile span {
  display: block;
  margin-top: 4px;
  color: var(--text-secondary);
  font-size: 11px;
}

.rank-list,
.revisit-list {
  margin-top: 10px;
}

.rank-list button,
.revisit-list button {
  display: flex;
  width: 100%;
  min-height: 56px;
  align-items: center;
  gap: 10px;
  padding: 8px 0;
  border: 0;
  border-bottom: 1px dashed var(--hairline-soft);
  background: transparent;
  color: var(--text-primary);
  text-align: left;
}

.rank-list button:last-child,
.revisit-list button:last-child {
  border-bottom: 0;
}

.rank-medal {
  display: inline-flex;
  width: 26px;
  height: 26px;
  flex-shrink: 0;
  align-items: center;
  justify-content: center;
  border-radius: 8px;
  background: #f5e6d2;
  color: var(--text-secondary);
  font-size: 12px;
  font-weight: 700;
}

.rank-medal svg {
  width: 15px;
  height: 15px;
}

.rank-medal.medal-1 {
  background: #fde2a8;
  color: #c2781a;
}

.rank-medal.medal-2 {
  background: #eceef1;
  color: #6b7683;
}

.rank-medal.medal-3 {
  background: #f6dec8;
  color: #a66233;
}

.stat-dish-thumb {
  width: 42px;
  height: 42px;
  flex-shrink: 0;
  border: 1.5px solid #e7cba9;
  border-radius: 10px;
  object-fit: cover;
}

.rank-list strong {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  font-size: 14.5px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.rank-list em {
  flex-shrink: 0;
  padding: 3px 8px;
  border-radius: 999px;
  background: var(--wood-soft);
  color: #9a6539;
  font-size: 11px;
  font-style: normal;
  font-weight: 600;
  white-space: nowrap;
}

.revisit-copy {
  display: flex;
  min-width: 0;
  flex: 1;
  flex-direction: column;
}

.revisit-copy span {
  overflow: hidden;
  font-size: 14.5px;
  font-weight: 600;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.revisit-copy small {
  margin-top: 3px;
  color: var(--text-secondary);
  font-size: 11.5px;
}

.empty-copy {
  margin: 15px 0 2px;
  color: var(--text-secondary);
  font-size: 14px;
  line-height: 1.6;
}

.timeline {
  margin-top: 14px;
  padding-left: 6px;
  border-left: 1.5px dashed var(--hairline-border);
}

.timeline article {
  position: relative;
  padding: 0 0 14px 16px;
  cursor: pointer;
}

.timeline article:last-child {
  padding-bottom: 0;
}

.timeline article > span {
  position: absolute;
  top: 10px;
  left: -5.5px;
  width: 10px;
  height: 10px;
  border: 2px solid #fffdf7;
  border-radius: 50%;
  background: var(--brand-color);
  box-shadow: 0 0 0 1px #d7b28c;
}

.timeline-diary {
  padding: 10px 12px;
  border: 1px solid var(--hairline-soft);
  border-radius: 12px;
  background: var(--card-warm);
}

.timeline-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
}

.timeline-diary strong {
  color: var(--text-primary);
  font-size: 14px;
}

.timeline-diary time {
  flex-shrink: 0;
  color: var(--wood-color);
  font-size: 11.5px;
}

.timeline-diary p {
  margin: 6px 0 0;
  color: var(--text-secondary);
  font-size: 13px;
  line-height: 1.55;
  white-space: pre-wrap;
}
</style>
