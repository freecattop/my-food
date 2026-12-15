<script setup>
import { catEmptyImg } from '../utils/illustrations'

defineProps({
  title: {
    type: String,
    default: '暂无内容'
  },
  description: {
    type: String,
    default: ''
  },
  compact: {
    type: Boolean,
    default: false
  }
})
</script>

<template>
  <section class="cat-empty-state" :class="{ compact }">
    <div class="cat-empty-stage">
      <img :src="catEmptyImg" alt="打盹小猫">
    </div>
    <h2>{{ title }}</h2>
    <p v-if="description">{{ description }}</p>
    <div v-if="$slots.default" class="cat-empty-actions">
      <slot />
    </div>
  </section>
</template>

<style scoped>
.cat-empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 36px 20px;
  text-align: center;
}

.cat-empty-state.compact {
  padding: 20px 14px;
}

.cat-empty-stage {
  display: flex;
  width: 144px;
  height: 112px;
  align-items: center;
  justify-content: center;
  margin-bottom: 12px;
  border-radius: 50%;
  background: radial-gradient(circle, #fdecd2 0%, rgba(253, 236, 210, 0.35) 68%, transparent 100%);
}

.cat-empty-state.compact .cat-empty-stage {
  width: 112px;
  height: 88px;
  margin-bottom: 8px;
}

.cat-empty-stage img {
  max-width: 118px;
  max-height: 94px;
  object-fit: contain;
  mix-blend-mode: multiply;
  pointer-events: none;
  user-select: none;
}

.cat-empty-state.compact .cat-empty-stage img {
  max-width: 92px;
  max-height: 74px;
}

.cat-empty-state h2 {
  margin: 0;
  color: var(--text-primary);
  font-size: 16px;
  font-weight: 700;
}

.cat-empty-state.compact h2 {
  font-size: 15px;
}

.cat-empty-state p {
  margin: 6px 0 0;
  max-width: 260px;
  color: var(--text-secondary);
  font-size: 13px;
  line-height: 1.55;
}

.cat-empty-actions {
  margin-top: 14px;
}
</style>
