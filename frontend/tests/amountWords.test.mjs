import { test } from "node:test";
import assert from "node:assert/strict";
import { amountWords } from "../src/amountWords.ts";

for (const [paise, expected] of [
  [0, "Zero rupees only"],
  [1, "One paisa only"],
  [50, "Fifty paise only"],
  [101, "One rupee and one paisa only"],
  [450050, "Four thousand five hundred rupees and fifty paise only"],
  [24835000, "Two lakh forty-eight thousand three hundred fifty rupees only"],
  [1000000000, "One crore rupees only"],
  [NaN, ""], [-1, ""], [1.5, ""], [Number.MAX_SAFE_INTEGER + 1, ""]
]) {
  test(String(paise), () => assert.equal(amountWords(paise), expected));
}
