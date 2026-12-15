import { imageUrl } from './bridge'
import catChefImg from '../assets/illustrations/cat-chef.png'
import catEmptyImg from '../assets/illustrations/cat-empty.jpg'
import cardFridgeImg from '../assets/illustrations/card-fridge.jpg'
import cardBlindboxImg from '../assets/illustrations/card-blindbox.jpg'
import cardBanquetImg from '../assets/illustrations/card-banquet.jpg'
import dishTomatoEggImg from '../assets/illustrations/dish-tomato-egg.jpg'
import dishBraisedPorkImg from '../assets/illustrations/dish-braised-pork.jpg'
import dishBroccoliImg from '../assets/illustrations/dish-broccoli.jpg'
import dishColaWingsImg from '../assets/illustrations/dish-cola-wings.jpg'
import dishMapoTofuImg from '../assets/illustrations/dish-mapo-tofu.jpg'
import dishDefaultImg from '../assets/illustrations/dish-default.jpg'

export {
  catChefImg,
  catEmptyImg,
  cardFridgeImg,
  cardBlindboxImg,
  cardBanquetImg,
  dishDefaultImg
}

const builtInDishMeta = [
  {
    matcher: (title) => /番茄炒蛋|西红柿炒蛋/.test(title),
    image: dishTomatoEggImg,
    flavor: '酸甜开胃',
    description: '酸甜多汁 · 国民下饭家常菜'
  },
  {
    matcher: (title) => /红烧肉/.test(title),
    image: dishBraisedPorkImg,
    flavor: '浓油赤酱',
    description: '浓油赤酱 · 软糯入口即化'
  },
  {
    matcher: (title) => /西兰花/.test(title),
    image: dishBroccoliImg,
    flavor: '清爽蒜香',
    description: '清爽脆嫩 · 少油快手青菜'
  },
  {
    matcher: (title) => /可乐鸡翅|鸡翅/.test(title),
    image: dishColaWingsImg,
    flavor: '鲜香入味',
    description: '焦糖鲜香 · 零失败人气硬菜'
  },
  {
    matcher: (title) => /麻婆豆腐/.test(title),
    image: dishMapoTofuImg,
    flavor: '麻辣下饭',
    description: '麻辣鲜香 · 嫩滑超级下饭'
  }
]

export function getRecipeCoverUrl(recipe) {
  if (recipe?.coverImage) return imageUrl(recipe.coverImage)
  const title = String(recipe?.title || '')
  const matched = builtInDishMeta.find((item) => item.matcher(title))
  return matched ? matched.image : dishDefaultImg
}

export function getRecipeFlavorTag(recipe, fallbackCategory = '') {
  const title = String(recipe?.title || '')
  const matched = builtInDishMeta.find((item) => item.matcher(title))
  if (matched) return matched.flavor
  const notes = String(recipe?.notes || '').trim()
  if (notes) return notes.slice(0, 12)
  return fallbackCategory || '家常美味'
}

export function getRecipeFlavorDescription(recipe, fallbackCategory = '') {
  const title = String(recipe?.title || '')
  const matched = builtInDishMeta.find((item) => item.matcher(title))
  if (matched) return matched.description
  const notes = String(recipe?.notes || '').trim()
  if (notes) return notes.length > 20 ? `${notes.slice(0, 20)}...` : notes
  return `${fallbackCategory || '家常美味'} · 暖心手作食谱`
}
