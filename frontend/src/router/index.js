import { createRouter, createWebHashHistory } from 'vue-router'
import HomePage from '../views/HomePage.vue'
import PlanManagePage from '../views/PlanManagePage.vue'
import CategoryManagePage from '../views/CategoryManagePage.vue'
import RecipeEditPage from '../views/RecipeEditPage.vue'
import RecipeDetailPage from '../views/RecipeDetailPage.vue'
import CookingSessionPage from '../views/CookingSessionPage.vue'

const router = createRouter({
  history: createWebHashHistory(),
  routes: [
    { path: '/', name: 'home', component: HomePage },
    { path: '/plans', name: 'plans', component: PlanManagePage },
    { path: '/categories', name: 'categories', component: CategoryManagePage },
    { path: '/recipe/new', name: 'recipe-new', component: RecipeEditPage },
    { path: '/recipe/:id/edit', name: 'recipe-edit', component: RecipeEditPage },
    { path: '/recipe/:id', name: 'recipe-detail', component: RecipeDetailPage },
    { path: '/cooking', name: 'cooking', component: CookingSessionPage }
  ]
})

export default router
