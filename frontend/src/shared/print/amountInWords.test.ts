import { amountInWords } from './amountInWords';

describe('amountInWords', () => {
  it.each([
    [0, 'Rupees Zero Only'],
    [196, 'Rupees One Hundred Ninety Six Only'],
    [1300, 'Rupees One Thousand Three Hundred Only'],
    [178616, 'Rupees One Lakh Seventy Eight Thousand Six Hundred Sixteen Only'],
    [
      12345678,
      'Rupees One Crore Twenty Three Lakh Forty Five Thousand Six Hundred Seventy Eight Only',
    ],
    [100.5, 'Rupees One Hundred and Fifty Paise Only'],
  ])('%s → %s', (n, words) => {
    expect(amountInWords(n)).toBe(words);
  });
});
