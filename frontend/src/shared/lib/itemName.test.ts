import { itemName } from './itemName';

it.each([
  ['Dolo 650', '650 mg', 'Dolo 650 mg'],
  ['Dolo 650 mg', '650 mg', 'Dolo 650 mg'],
  ['Dolo', '650 mg', 'Dolo 650 mg'],
  ['Pan 40', '20 mg', 'Pan 40 20 mg'],
  ['Cough Syrup', '', 'Cough Syrup'],
])('%s + %s → %s', (brand, strength, expected) => {
  expect(itemName(brand, strength)).toBe(expected);
});
