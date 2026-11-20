import { createRouter, createWebHashHistory } from 'vue-router'
import HomePage from '../views/HomePage.vue'
import PlanManagePage from '../views/PlanManagePage.vue'
import CategoryManagePage from '../views/CategoryManagePage.vue'
import RecipeEditPage from '../views/RecipeEditPage.vue'
import RecipeDetailPage from '../views/RecipeDetailPage.vue'
import CookingSessionPage from '../views/CookingSessionPage.vue'
import DataSharePage from '../views/DataSharePage.vue'
import ImportPreviewPage from '../views/ImportPreviewPage.vue'
import GuidePage from '../views/GuidePage.vue'
import FridgePage from '../views/FridgePage.vue'
import BlindBoxPage from '../views/BlindBoxPage.vue'
import BanquetPlannerPage from '../views/BanquetPlannerPage.vue'
import CookingStatsPage from '../views/CookingStatsPage.vue'
import LicensePage from '../views/LicensePage.vue'

const router = createRouter({
  history: createWebHashHistory(),
  routes: [
    { path: '/', name: 'home', component: HomePage },
    { path: '/plans', name: 'plans', component: PlanManagePage },
    { path: '/categories', name: 'categories', component: CategoryManagePage },
    { path: '/recipe/new', name: 'recipe-new', component: RecipeEditPage },
    { path: '/recipe/:id/edit', name: 'recipe-edit', component: RecipeEditPage },
    { path: '/recipe/:id', name: 'recipe-detail', component: RecipeDetailPage },
    { path: '/cooking', name: 'cooking', component: CookingSessionPage },
    { path: '/data-share', name: 'data-share', component: DataSharePage },
    { path: '/import-preview', name: 'import-preview', component: ImportPreviewPage },
    { path: '/guide', name: 'guide', component: GuidePage },
    { path: '/fridge', name: 'fridge', component: FridgePage },
    { path: '/blind-box', name: 'blind-box', component: BlindBoxPage },
    { path: '/banquet', name: 'banquet', component: BanquetPlannerPage },
    { path: '/stats', name: 'stats', component: CookingStatsPage },
    { path: '/license', name: 'license', component: LicensePage }
  ]
})

export default router
