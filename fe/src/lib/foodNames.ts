/** Split only explicit separators outside parentheses. While typing, wait after "1." or "1/". */
export function splitFoodNames(description: string, typing = false): string[] {
  const parts: string[] = []
  let start = 0
  let depth = 0
  for (let i = 0; i < description.length; i++) {
    const char = description[i]
    if (char === '(') depth++
    if (char === ')') depth = Math.max(0, depth - 1)
    if (depth > 0 || !',;.\r\n/|+•，；。、'.includes(char)) continue
    const previousIsDigit = /[0-9]/.test(description[i - 1] ?? '')
    const nextIsDigit = /[0-9]/.test(description[i + 1] ?? '')
    if (',./'.includes(char) && previousIsDigit
      && (nextIsDigit || (typing && i === description.length - 1))) continue
    parts.push(description.slice(start, i))
    start = i + 1
  }
  parts.push(description.slice(start))
  return parts
}

/** Keep whole dish names, including spaces, and count a dish only once per meal. */
export function parseFoodNames(description: string): string[] {
  const names = new Map<string, string>()
  for (const part of splitFoodNames(description)) {
    const name = part.normalize('NFC').replace(/\s+/g, ' ').trim()
    if (!/\p{L}/u.test(name)) continue
    const key = name.toLowerCase().replace(/đ/g, 'd').normalize('NFD').replace(/\p{M}/gu, '')
    if (!names.has(key)) names.set(key, name)
  }
  return [...names.values()]
}
