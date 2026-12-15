<script setup>
import { onMounted, ref } from 'vue'
import { showFailToast } from 'vant'
import { useAppStore } from './stores/app'

const store = useAppStore()
const loadError = ref('')

async function initialize() {
  loadError.value = ''
  try {
    await store.refresh()
  } catch (error) {
    loadError.value = error.message || '数据加载失败'
    showFailToast(loadError.value)
  }
}

onMounted(initialize)
</script>

<template>
  <van-config-provider theme="light">
    <main class="app-shell">
      <van-loading v-if="!store.state.initialized && !loadError" class="page-loading" vertical>正在准备菜谱本</van-loading>
      <van-empty v-else-if="!store.state.initialized" class="page-loading" image="error" :description="loadError">
        <van-button type="primary" size="small" @click="initialize">重新加载</van-button>
      </van-empty>
      <router-view v-else v-slot="{ Component }">
        <transition name="page-fade" mode="out-in">
          <component :is="Component" />
        </transition>
      </router-view>
    </main>
  </van-config-provider>
</template>
