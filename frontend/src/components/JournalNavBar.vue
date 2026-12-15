<script setup>
defineProps({
  title: {
    type: String,
    default: ''
  },
  backText: {
    type: String,
    default: '返回'
  },
  showBack: {
    type: Boolean,
    default: true
  }
})

const emit = defineEmits(['back'])
</script>

<template>
  <header class="journal-nav-wrap">
    <div class="journal-nav-bar">
      <div class="journal-nav-side left">
        <button v-if="showBack" class="journal-back-btn" type="button" @click="emit('back')">
          <svg viewBox="0 0 16 16" fill="none" aria-hidden="true">
            <path d="M10 3.5L5.5 8L10 12.5" stroke="#7E4F2C" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" />
          </svg>
          <span>{{ backText }}</span>
        </button>
      </div>
      <h1 class="journal-nav-title">{{ title }}</h1>
      <div class="journal-nav-side right">
        <slot name="right" />
      </div>
    </div>
    <svg class="journal-nav-wave" viewBox="0 0 390 14" preserveAspectRatio="none" aria-hidden="true">
      <path d="M0 8C65 2 130 13 195 8C260 3 325 12 390 7" fill="none" stroke="#DDBB98" stroke-width="1.5" stroke-linecap="round" />
    </svg>
  </header>
</template>

<style scoped>
.journal-nav-wrap {
  position: sticky;
  top: 0;
  z-index: 25;
  margin-top: -8px;
  background: linear-gradient(180deg, #fde8c8 0%, #fdf2df 78%, #fff7ea 100%);
}

.journal-nav-bar {
  display: grid;
  grid-template-columns: minmax(76px, 1fr) auto minmax(76px, 1fr);
  align-items: center;
  min-height: 52px;
  padding: max(6px, env(safe-area-inset-top)) 14px 4px;
  gap: 8px;
}

.journal-nav-side {
  display: flex;
  align-items: center;
}

.journal-nav-side.left {
  justify-content: flex-start;
}

.journal-nav-side.right {
  justify-content: flex-end;
}

.journal-back-btn {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  min-height: 32px;
  padding: 0 11px 0 8px;
  border: 1.5px solid #dab793;
  border-radius: 999px;
  background: #fffbf2;
  color: #6b4325;
  font-size: 13px;
  font-weight: 600;
  box-shadow: 0 2px 5px rgba(154, 102, 53, 0.08);
}

.journal-back-btn svg {
  width: 14px;
  height: 14px;
  flex-shrink: 0;
}

.journal-nav-title {
  margin: 0;
  max-width: 210px;
  overflow: hidden;
  color: #53341f;
  font-size: 17px;
  font-weight: 700;
  letter-spacing: 0.6px;
  text-align: center;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.journal-nav-wave {
  display: block;
  width: 100%;
  height: 11px;
  pointer-events: none;
}
</style>
