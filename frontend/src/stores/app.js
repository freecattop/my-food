import { computed, reactive } from 'vue'
import { callNative } from '../utils/bridge'

const state = reactive({
  plans: [],
  categories: [],
  recipes: [],
  selectedPlanId: 0,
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

async function refresh() {
  state.loading = true
  try {
    applyBootstrap(await callNative('getBootstrapState'))
  } finally {
    state.loading = false
  }
}

async function mutate(method, payload) {
  await callNative(method, payload)
  await refresh()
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
    getCategoryRecipeCount: (categoryId) => callNative('getCategoryRecipeCount', { categoryId }),
    getRecipeDetail: (recipeId) => callNative('getRecipeDetail', { recipeId }),
    async saveRecipe(recipe) {
      const detail = await callNative('saveRecipe', recipe)
      await refresh()
      return detail
    },
    deleteRecipe: (recipeId) => mutate('deleteRecipe', { recipeId }),
    searchRecipes(categoryId, keyword) {
      return callNative('searchRecipes', {
        planId: state.selectedPlanId,
        categoryId,
        keyword
      })
    },
    pickAndCompressImage: () => callNative('pickAndCompressImage')
  }
}
