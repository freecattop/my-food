import { createRouter, createWebHashHistory } from 'vue-router'
import HomePage from '../views/HomePage.vue'
import PlanManagePage from '../views/PlanManagePage.vue'
import CategoryManagePage from '../views/CategoryManagePage.vue'

const router = createRouter({
  history: createWebHashHistory(),
  routes: [
    { path: '/', name: 'home', component: HomePage },
    { path: '/plans', name: 'plans', component: PlanManagePage },
    { path: '/categories', name: 'categories', component: CategoryManagePage }
  ]
})

export default router