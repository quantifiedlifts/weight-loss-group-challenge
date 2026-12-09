/**
 * Solo tracking — log weight + measurements without being in a group.
 * Same six measurements as the group table: waist, chest, hips, arm,
 * thigh, neck. All optional; starting weight is the only required bit.
 * DB stores kg/cm; display converts at the edge.
 */

import type { UnitPref } from './types'

export interface SoloWeighIn {
  id: string
  user_id: string
  weighed_on: string
  weight_kg: number
  recorded_at: string
}

export interface SoloMeasurement {
  id: string
  user_id: string
  measured_on: string
  waist_cm: number | null
  chest_cm: number | null
  hips_cm: number | null
  arm_cm: number | null
  thigh_cm: number | null
  neck_cm: number | null
  recorded_at: string
}

export const SOLO_MEASURE_FIELDS: {
  key: keyof SoloMeasurement
  label: string
}[] = [
  { key: 'waist_cm', label: 'Waist' },
  { key: 'chest_cm', label: 'Chest' },
  { key: 'hips_cm', label: 'Hips' },
  { key: 'arm_cm', label: 'Arm' },
  { key: 'thigh_cm', label: 'Thigh' },
  { key: 'neck_cm', label: 'Neck' },
]

const CM_PER_IN = 2.54

/** Sum of the fields provided in one measurement set, in cm. */
export function totalCm(m: SoloMeasurement): number {
  let total = 0
  for (const f of SOLO_MEASURE_FIELDS) {
    const v = m[f.key]
    if (typeof v === 'number') total += v
  }
  return total
}

/**
 * Inches lost so far: for each field present in BOTH the first and the
 * latest set, (first − latest), summed. Fields missing from either set
 * don't count — you can't claim inches you never measured.
 */
export function inchesDown(first: SoloMeasurement, latest: SoloMeasurement): number {
  let downCm = 0
  for (const f of SOLO_MEASURE_FIELDS) {
    const a = first[f.key]
    const b = latest[f.key]
    if (typeof a === 'number' && typeof b === 'number') downCm += a - b
  }
  return downCm / CM_PER_IN
}

export function formatTotal(
  m: SoloMeasurement,
  unitPref: UnitPref,
): string {
  const cm = totalCm(m)
  if (unitPref === 'kg') return `${cm.toFixed(1)} cm`
  return `${(cm / CM_PER_IN).toFixed(1)} in`
}

/** % of body weight lost from first solo weigh-in to latest. */
export function soloPctLost(first: SoloWeighIn, latest: SoloWeighIn): number {
  if (!first || !latest || first.weight_kg <= 0) return 0
  return ((first.weight_kg - latest.weight_kg) / first.weight_kg) * 100
}

export function todayIso(): string {
  return new Date().toISOString().slice(0, 10)
}
