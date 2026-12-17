import assert from 'node:assert/strict'
import test from 'node:test'
import { parseFoodNames, splitFoodNames } from '../src/lib/foodNames.ts'

test('keeps whole dishes separate even when they share words', () => {
  assert.deepEqual(parseFoodNames('Sữa chua, Sữa đậu nành; Cơm gà\nCanh chua'),
    ['Sữa chua', 'Sữa đậu nành', 'Cơm gà', 'Canh chua'])
})

test('deduplicates case, accent and whitespace variations within a meal', () => {
  assert.deepEqual(parseFoodNames(' Sữa  chua, SUA CHUA; Sữa chua\nĐậu phụ, dau phu'),
    ['Sữa chua', 'Đậu phụ'])
})

test('ignores empty or punctuation-only dishes and preserves legacy phrases', () => {
  assert.deepEqual(parseFoodNames(' , ;\r\n... , 123'), [])
  assert.deepEqual(parseFoodNames('Cơm gà với canh rau'), ['Cơm gà với canh rau'])
})

test('round trips tags through the diary description without losing dish boundaries', () => {
  const dishes = ['Phở bò', 'Sữa chua Hy Lạp', 'Bánh mì (ít cay)']
  assert.deepEqual(parseFoodNames(dishes.join(', ')), dishes)
})

test('accepts common punctuation and pasted bullet lists', () => {
  assert.deepEqual(parseFoodNames('Phở bò. Cơm gà / Canh rau + Sữa chua | Đậu phụ\n• Bánh mì\n• Chuối'),
    ['Phở bò', 'Cơm gà', 'Canh rau', 'Sữa chua', 'Đậu phụ', 'Bánh mì', 'Chuối'])
  assert.deepEqual(parseFoodNames('Cơm，Canh；Sữa。Chuối、Táo'), ['Cơm', 'Canh', 'Sữa', 'Chuối', 'Táo'])
})

test('preserves decimals, fractions, hyphens and punctuation inside parentheses', () => {
  const dishes = ['Sữa 1.5% béo', 'Sữa 1,5% béo', '1/2 quả táo', 'Sữa chua (ít đường; 1/2 hộp)', 'Bánh mì pa-tê']
  assert.deepEqual(parseFoodNames(dishes.join('. ')), dishes)
  assert.deepEqual(parseFoodNames(dishes.join(', ')), dishes)
})

test('waits for the next character before splitting a numeric separator during typing', () => {
  for (const input of ['Sữa 1.', 'Sữa 1,', 'Táo 1/', 'Sữa 1.5', 'Sữa 1,5', 'Táo 1/2']) {
    assert.deepEqual(splitFoodNames(input, true), [input])
  }
  assert.deepEqual(splitFoodNames('Sữa 1. ', true), ['Sữa 1', ' '])
  assert.deepEqual(splitFoodNames('Cơm gà.', true), ['Cơm gà', ''])
  assert.deepEqual(parseFoodNames('Sữa 1.'), ['Sữa 1'])
})
