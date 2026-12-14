import { test } from "node:test";
import assert from "node:assert/strict";
import { amountWords } from "../src/amountWords.ts";

for (const [paise, expected] of [
  [0, "Zero Rupees Only"],
  [1, "One Paisa Only"],
  [50, "Fifty Paise Only"],
  [101, "One Rupee And One Paisa Only"],
  [450050, "Four Thousand Five Hundred Rupees And Fifty Paise Only"],
  [24835000, "Two Lakh Forty-Eight Thousand Three Hundred Fifty Rupees Only"],
  [1000000000, "One Crore Rupees Only"],
  [2540051, "Twenty-Five Thousand Four Hundred Rupees And Fifty-One Paise Only"],
  [NaN, ""], [-1, ""], [1.5, ""], [Number.MAX_SAFE_INTEGER + 1, ""]
]) {
  test(String(paise), () => assert.equal(amountWords(paise), expected));
}
