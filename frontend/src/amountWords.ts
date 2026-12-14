const small =
  "zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen".split(
    " ",
  );
const tens = [
  "",
  "",
  "twenty",
  "thirty",
  "forty",
  "fifty",
  "sixty",
  "seventy",
  "eighty",
  "ninety",
];
const scales: [number, string][] = [
  [10000000, "crore"],
  [100000, "lakh"],
  [1000, "thousand"],
  [100, "hundred"],
];

function words(n: number): string {
  if (n < 20) return small[n];
  if (n < 100)
    return tens[Math.floor(n / 10)] + (n % 10 ? "-" + small[n % 10] : "");
  for (const [size, unit] of scales) {
    if (n >= size)
      return (
        words(Math.floor(n / size)) +
        " " +
        unit +
        (n % size ? " " + words(n % size) : "")
      );
  }
  return "";
}

export function amountWords(paise: number): string {
  if (!Number.isSafeInteger(paise) || paise < 0) return "";
  const r = Math.floor(paise / 100),
    p = paise % 100;
  const parts = [];
  if (r || !p) parts.push(words(r) + (r === 1 ? " rupee" : " rupees"));
  if (p) parts.push(words(p) + (p === 1 ? " paisa" : " paise"));
  const text = parts.join(" and ") + " only";
  return text.replace(/\b[a-z]/g, (letter) => letter.toUpperCase());
}
