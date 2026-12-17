import { apiClient } from '../lib/axios'
import { extractErrorMessage } from '../lib/errors'

export interface FoodDiaryEntry {
  id: number
  eatenAt: string
  description: string
  mealType: MealType
  symptomsAfterMeal: string | null
  symptomOnsetMinutes: number | null
  notes: string | null
}

export type MealType = 'BREAKFAST' | 'LUNCH' | 'DINNER' | 'SNACK' | 'OTHER'

export interface FoodDiaryListResponse {
  items: FoodDiaryEntry[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export interface FoodDiaryEntryRequest {
  eatenAt: string
  description: string
  mealType: MealType
  symptomsAfterMeal: string | null
  symptomOnsetMinutes: number | null
  notes: string | null
}

export interface DailyCountPoint {
  date: string
  count: number
}

export interface FoodDiaryFilters {
  /** Calendar day in Vietnam time, formatted as YYYY-MM-DD. */
  date?: string
  /** Dish name or free-text search. */
  keyword?: string
  /** Match a whole dish for evidence links from the sensitivity analysis. */
  exactFood?: boolean
  /** Analysis window used together with keyword. */
  days?: number
}

/** UC0020 - 1 muc nhat ky an uong dang nam trong thung rac. */
export interface FoodDiaryTrashItem {
  entry: FoodDiaryEntry
  deletedAt: string
  purgeAt: string
}

export interface FoodDiaryTrashPage {
  items: FoodDiaryTrashItem[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export async function listFoodDiary(
  page = 0,
  size = 20,
  filters: FoodDiaryFilters = {},
): Promise<FoodDiaryListResponse> {
  try {
    const { data } = await apiClient.get<FoodDiaryListResponse>('/patient/food-diary', {
      params: { page, size, ...filters },
    })
    return data
  } catch (error) {
    throw extractErrorMessage(error, 'Không thể tải nhật ký ăn uống. Vui lòng thử lại.')
  }
}

export async function getFoodDiaryTrend(days = 30): Promise<DailyCountPoint[]> {
  try {
    const { data } = await apiClient.get<{ points: DailyCountPoint[] }>('/patient/food-diary/trend', { params: { days } })
    return data.points
  } catch (error) {
    throw extractErrorMessage(error, 'Không thể tải xu hướng ăn uống. Vui lòng thử lại.')
  }
}

export async function createFoodDiaryEntry(payload: FoodDiaryEntryRequest): Promise<FoodDiaryEntry> {
  try {
    const { data } = await apiClient.post<FoodDiaryEntry>('/patient/food-diary', payload)
    return data
  } catch (error) {
    throw extractErrorMessage(error, 'Không thể thêm nhật ký ăn uống. Vui lòng thử lại.')
  }
}

export async function updateFoodDiaryEntry(id: number, payload: FoodDiaryEntryRequest): Promise<FoodDiaryEntry> {
  try {
    const { data } = await apiClient.put<FoodDiaryEntry>(`/patient/food-diary/${id}`, payload)
    return data
  } catch (error) {
    throw extractErrorMessage(error, 'Không thể sửa nhật ký ăn uống. Vui lòng thử lại.')
  }
}

export async function deleteFoodDiaryEntry(id: number): Promise<void> {
  try {
    await apiClient.delete(`/patient/food-diary/${id}`)
  } catch (error) {
    throw extractErrorMessage(error, 'Không thể xoá nhật ký ăn uống. Vui lòng thử lại.')
  }
}

export async function listFoodDiaryTrash(page = 0, size = 20): Promise<FoodDiaryTrashPage> {
  try {
    const { data } = await apiClient.get<FoodDiaryTrashPage>('/patient/food-diary/trash', { params: { page, size } })
    return data
  } catch (error) {
    throw extractErrorMessage(error, 'Không thể tải thùng rác. Vui lòng thử lại.')
  }
}

/** UC0020 - khoi phuc 1 muc tu thung rac. */
export async function restoreFoodDiaryEntry(id: number): Promise<FoodDiaryEntry> {
  try {
    const { data } = await apiClient.post<FoodDiaryEntry>(`/patient/food-diary/${id}/restore`)
    return data
  } catch (error) {
    throw extractErrorMessage(error, 'Không thể khôi phục. Vui lòng thử lại.')
  }
}
