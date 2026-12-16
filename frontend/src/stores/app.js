import { computed, reactive } from 'vue'
import { callNative } from '../utils/bridge'

const state = reactive({
  plans: [],
  categories: [],
  recipes: [],
  selectedPlanId: 0,
  activeCooking: null,
  timers: [],
  activeTimer: null,
  timerRemainingMillis: 0,
  timerPermissions: null,
  importPreview: null,
  license: null,
  loading: false,
  initialized: false
})

function applyBootstrap(payload) {
  state.plans = payload.plans || []
  state.categories = payload.categories || []
  state.recipes = payload.recipes || []
  state.selectedPlanId = payload.selectedPlanId || 0
  state.initialized = true
}

function applyCookingState(payload) {
  state.activeCooking = payload?.session ? payload : null
  const timers = Array.isArray(payload?.timers)
    ? payload.timers
    : (payload?.activeTimer ? [{ ...payload.activeTimer, remainingMillis: Number(payload.remainingMillis || 0) }] : [])
  state.timers = timers
  state.activeTimer = payload?.activeTimer || timers[0] || null
  state.timerRemainingMillis = Number(payload?.remainingMillis || state.activeTimer?.remainingMillis || 0)
  state.timerPermissions = payload?.permissions || null
}

async function refresh() {
  state.loading = true
  try {
    const [bootstrap, cookingState, license] = await Promise.all([
      callNative('getBootstrapState'),
      callNative('getCookingState'),
      callNative('getLicenseState')
    ])
    applyBootstrap(bootstrap)
    applyCookingState(cookingState)
    state.license = license
  } finally {
    state.loading = false
  }
}

async function mutate(method, payload) {
  await callNative(method, payload)
  await refresh()
}

async function mutateCooking(method, payload = {}) {
  const result = await callNative(method, payload)
  applyCookingState(result)
  return result
}

export function useAppStore() {
  return {
    state,
    currentPlan: computed(() => state.plans.find((item) => item.id === state.selectedPlanId) || null),
    refresh,
    createPlan: (name) => mutate('createPlan', { name }),
    renamePlan: (planId, name) => mutate('renamePlan', { planId, name }),
    selectPlan: (planId) => mutate('selectPlan', { planId }),
    deletePlan: (planId) => mutate('deletePlan', { planId }),
    clearPlan: (planId) => mutate('clearPlan', { planId }),
    createCategory: (planId, name) => mutate('createCategory', { planId, name }),
    renameCategory: (categoryId, name) => mutate('renameCategory', { categoryId, name }),
    deleteCategory: (categoryId) => mutate('deleteCategory', { categoryId }),
    getPlanRecipeCount: (planId) => callNative('getPlanRecipeCount', { planId }),
    getPlanImpact: (planId) => callNative('getPlanImpact', { planId }),
    getCategoryRecipeCount: (categoryId) => callNative('getCategoryRecipeCount', { categoryId }),
    async refreshLicense() {
      state.license = await callNative('getLicenseState')
      return state.license
    },
    async activateLicense(code) {
      const result = await callNative('activateLicense', { code })
      state.license = result?.state || await callNative('getLicenseState')
      return result
    },
    listFridgeItems: (planId = state.selectedPlanId) => callNative('listFridgeItems', { planId }),
    saveFridgeItem: (item) => callNative('saveFridgeItem', item),
    deleteFridgeItem: (id) => callNative('deleteFridgeItem', { id }),
    deleteFridgeItems: (ids) => callNative('deleteFridgeItems', { ids }),
    getFridgeRecommendations: (planId = state.selectedPlanId) => callNative('getFridgeRecommendations', { planId }),
    drawBlindBox: (payload) => callNative('drawBlindBox', { planId: state.selectedPlanId, ...payload }),
    generateBanquetMenu: (payload) => callNative('generateBanquetMenu', { planId: state.selectedPlanId, ...payload }),
    getRecipeDetail: (recipeId) => callNative('getRecipeDetail', { recipeId }),
    async saveRecipe(recipe) {
      const detail = await callNative('saveRecipe', recipe)
      await refresh()
      return detail
    },
    deleteRecipe: (recipeId) => mutate('deleteRecipe', { recipeId }),
    searchRecipes(categoryId, keyword, planId = state.selectedPlanId) {
      return callNative('searchRecipes', {
        planId,
        categoryId,
        keyword
      })
    },
    pickAndCompressImage: () => callNative('pickAndCompressImage'),
    getCookingState: async () => {
      const result = await callNative('getCookingState')
      applyCookingState(result)
      return result
    },
    startCooking: (recipeId, replaceExisting = false) => mutateCooking('startCooking', { recipeId, replaceExisting }),
    updateCookingProgress: (checkedIngredientIds, completedStepIds) => mutateCooking('updateCookingProgress', { checkedIngredientIds, completedStepIds }),
    async finishCooking(recordCount = true, reviewNote = '') {
      const result = await mutateCooking('finishCooking', { recordCount, reviewNote })
      await refresh()
      return result
    },
    async recordManualCook(recipeId, reviewNote = '') {
      const result = await callNative('recordManualCook', { recipeId, reviewNote })
      await refresh()
      return result
    },
    getRecipeCookingLogs: (recipeId) => callNative('getRecipeCookingLogs', { recipeId }),
    getCookingStats: (planId = state.selectedPlanId) => callNative('getCookingStats', { planId }),
    startTimer: (payload) => mutateCooking('startTimer', payload),
    startStandaloneTimer: (durationSeconds, label = '做菜倒计时') => mutateCooking('startStandaloneTimer', { durationSeconds, label }),
    pauseTimer: (timerId = 0) => mutateCooking('pauseTimer', { timerId }),
    resumeTimer: (timerId = 0) => mutateCooking('resumeTimer', { timerId }),
    cancelTimer: (timerId = 0) => mutateCooking('cancelTimer', { timerId }),
    setKeepScreenOn: (enabled) => callNative('setKeepScreenOn', { enabled }),
    requestTimerPermissions: () => callNative('requestTimerPermissions'),
    speakText: (text, rate = 1.0) => callNative('speakText', { text, rate }),
    stopSpeech: () => callNative('stopSpeech'),
    setVolumeKeyNavEnabled: (enabled) => callNative('setVolumeKeyNavEnabled', { enabled: Boolean(enabled) }),
    exportRecipe: (recipeId) => callNative('exportRecipe', { recipeId }),
    generateRecipeQrCode: (recipeId) => callNative('generateRecipeQrCode', { recipeId }),
    exportPlan: (planId) => callNative('exportPlan', { planId }),
    exportAllBackup: () => callNative('exportAllBackup'),
    pickImportFile: () => callNative('pickImportFile'),
    async scanRecipeQrCode() {
      const preview = await callNative('scanRecipeQrCode')
      state.importPreview = preview
      return preview
    },
    async prepareImportFromPendingUri() {
      const preview = await callNative('prepareImportFromPendingUri')
      state.importPreview = preview
      return preview
    },
    async commitImport(previewToken, targetPlanId, customTitle = '') {
      const result = await callNative('commitImport', { previewToken, targetPlanId, customTitle })
      state.importPreview = null
      await refresh()
      return result
    },
    async discardImportPreview(previewToken) {
      if (previewToken) await callNative('discardImportPreview', { previewToken })
      state.importPreview = null
    }
  }
}
