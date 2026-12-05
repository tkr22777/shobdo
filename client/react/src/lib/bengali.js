const BENGALI_DIGITS = '০১২৩৪৫৬৭৮৯';

// 200 -> "২০০"
export function toBengaliDigits(value) {
  return String(value).replace(/\d/g, d => BENGALI_DIGITS[d]);
}
