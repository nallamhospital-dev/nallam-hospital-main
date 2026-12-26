import { useMutation, useQueryClient } from '@tanstack/react-query';
import { Info, Package, Pill, Save, Syringe } from 'lucide-react';
import { useState } from 'react';
import { useToast } from '@/shared/hooks/useToast';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { Field } from '@/shared/ui/Field';
import { Input } from '@/shared/ui/Input';
import { Modal } from '@/shared/ui/Modal';
import {
  FORMS,
  GENERAL_GROUPS,
  GST_RATES,
  ITEM_TYPE,
  ITEM_TYPES,
  ITEMS_KEY,
  MEDICINE_CATEGORIES,
  messageOf,
  saveItem,
  UNITS,
  type Item,
  type ItemRequest,
  type ItemType,
} from '../api';

const ICON = { MEDICINE: Pill, CONSUMABLE: Syringe, GENERAL: Package } as const;
const FORM = 'item-form';

type TextKey = Exclude<keyof ItemRequest, 'itemType' | 'conversion' | 'version'>;

function defaults(
  type: ItemType,
): Pick<ItemRequest, 'category' | 'form' | 'unit' | 'gstPct' | 'reorderLevel' | 'minStockLevel'> {
  const general = type === 'GENERAL';
  return {
    category: general
      ? 'Housekeeping'
      : type === 'CONSUMABLE'
        ? 'Medical Consumables'
        : 'Analgesic',
    form: general ? '' : type === 'CONSUMABLE' ? 'Consumable' : 'Tablet',
    unit: type === 'MEDICINE' ? 'Strip' : 'Piece',
    gstPct: general ? '18' : '12',
    reorderLevel: general ? '5' : '20',
    minStockLevel: general ? '2' : '10',
  };
}

function initial(item: Item | null, type: ItemType): ItemRequest {
  if (item) {
    return {
      itemType: item.itemType,
      brandName: item.brandName,
      genericName: item.genericName ?? '',
      composition: item.composition ?? '',
      strength: item.strength ?? '',
      form: item.form ?? '',
      manufacturer: item.manufacturer ?? '',
      category: item.category ?? '',
      unit: item.unit,
      packSize: item.packSize ?? '',
      purchaseUnit: item.purchaseUnit ?? '',
      conversion: item.conversion,
      hsnCode: item.hsnCode ?? '',
      gstPct: String(Number(item.gstPct)),
      reorderLevel: String(Number(item.reorderLevel)),
      minStockLevel: String(Number(item.minStockLevel)),
      storage: item.storage ?? '',
      barcode: item.barcode ?? '',
      version: item.version,
    };
  }
  return {
    itemType: type,
    brandName: '',
    genericName: '',
    composition: '',
    strength: '',
    manufacturer: '',
    packSize: '',
    purchaseUnit: '',
    conversion: 1,
    hsnCode: '',
    storage: '',
    barcode: '',
    version: 0,
    ...defaults(type),
  };
}

/** M-6, as the store types; the server checks it again. */
function problemOf(f: ItemRequest): string | null {
  const general = f.itemType === 'GENERAL';
  if (!f.brandName.trim()) return 'Enter the item name.';
  if (!general && !f.genericName.trim()) return 'Enter the generic name.';
  if (f.itemType === 'MEDICINE' && !f.strength.trim()) return 'Enter the strength of the medicine.';
  if (!general && !f.manufacturer.trim()) return 'Enter the manufacturer.';
  if (!Number.isInteger(f.conversion) || f.conversion < 1)
    return 'Unit conversion must be 1 or more.';
  if (!/^(\d{4,8})?$/.test(f.hsnCode.trim())) return 'HSN is 4 to 8 digits.';
  if (!/^(\d{1,7}(\.\d{1,3})?)?$/.test(f.reorderLevel.trim()))
    return 'Reorder level must be 0 or more.';
  if (!/^(\d{1,7}(\.\d{1,3})?)?$/.test(f.minStockLevel.trim()))
    return 'Minimum stock must be 0 or more.';
  return null;
}

/** Add / edit item (demo openMedicineForm): the type switch decides which fields are asked. */
export function ItemFormModal({
  item,
  defaultType,
  onClose,
}: {
  item: Item | null;
  defaultType: ItemType;
  onClose: () => void;
}) {
  const queryClient = useQueryClient();
  const toast = useToast();
  const [form, setForm] = useState<ItemRequest>(() => initial(item, defaultType));
  const [problem, setProblem] = useState<string | null>(null);
  const save = useMutation({
    mutationFn: (body: ItemRequest) => saveItem(item ? item.id : null, body),
    onSuccess: (saved) => {
      toast(
        item
          ? `${saved.brandName} updated.`
          : `${saved.brandName} added as ${saved.code} (${ITEM_TYPE[saved.itemType].label}).`,
        'success',
      );
      void queryClient.invalidateQueries({ queryKey: ITEMS_KEY });
      onClose();
    },
  });
  const type = form.itemType;
  const general = type === 'GENERAL';
  const set = <K extends keyof ItemRequest>(key: K, value: ItemRequest[K]) => {
    setForm((f) => ({ ...f, [key]: value }));
  };
  const text = (key: TextKey, max: number, placeholder = '') => (
    <Input
      id={`item-${key}`}
      maxLength={max}
      placeholder={placeholder}
      value={form[key]}
      onChange={(e) => {
        set(key, e.target.value);
      }}
    />
  );
  const select = (key: TextKey, options: readonly string[]) => (
    <select
      id={`item-${key}`}
      className="input"
      value={form[key]}
      onChange={(e) => {
        set(key, e.target.value);
      }}
    >
      {[...new Set([...options, form[key]])].filter(Boolean).map((o) => (
        <option key={o}>{o}</option>
      ))}
    </select>
  );
  const req = <span className="req">*</span>;
  const failure = problem ?? (save.isError ? messageOf(save.error) : null);

  return (
    <Modal
      title={item ? `Edit ${item.brandName}` : 'Add item'}
      size="lg"
      onClose={onClose}
      footer={
        <>
          <Button onClick={onClose}>Cancel</Button>
          <Button variant="primary" type="submit" form={FORM} busy={save.isPending}>
            <Save aria-hidden="true" />
            {item ? 'Save changes' : 'Add item'}
          </Button>
        </>
      }
    >
      <form
        id={FORM}
        className="form-grid"
        noValidate
        onSubmit={(e) => {
          e.preventDefault();
          const found = problemOf(form);
          setProblem(found);
          if (!found) {
            save.mutate({
              ...form,
              hsnCode: form.hsnCode.trim(),
              reorderLevel: form.reorderLevel.trim() || '0',
              minStockLevel: form.minStockLevel.trim() || '0',
            });
          }
        }}
      >
        {failure ? (
          <div className="col-12">
            <Alert tone="danger">{failure}</Alert>
          </div>
        ) : null}
        <div className="col-12">
          <div className="type-switch" role="radiogroup" aria-label="Item type">
            {ITEM_TYPES.map((t) => {
              const Icon = ICON[t];
              return (
                <label key={t} className={t === type ? 'type-opt on' : 'type-opt'}>
                  <input
                    type="radio"
                    name="itemType"
                    value={t}
                    checked={t === type}
                    onChange={() => {
                      setForm((f) => ({ ...f, itemType: t, ...defaults(t) }));
                    }}
                  />
                  <Icon aria-hidden="true" />
                  <span>
                    <strong>{ITEM_TYPE[t].label}</strong>
                    <small>{ITEM_TYPE[t].hint}</small>
                  </span>
                </label>
              );
            })}
          </div>
        </div>
        <div className="col-12 section-title">Identification</div>
        <Field className="col-3" label="Item Code" htmlFor="item-code">
          <Input id="item-code" value={item ? item.code : 'Auto-generated'} readOnly />
        </Field>
        <Field
          className={general ? 'col-9' : 'col-5'}
          label={
            <>
              {general ? 'Item name' : 'Brand Name'} {req}
            </>
          }
          htmlFor="item-brandName"
        >
          {text('brandName', 120, general ? 'e.g. Phenyl 5 L can' : '')}
        </Field>
        {general ? null : (
          <>
            <Field className="col-4" label={<>Generic Name {req}</>} htmlFor="item-genericName">
              {text('genericName', 160)}
            </Field>
            <Field className="col-8" label="Composition" htmlFor="item-composition">
              {text(
                'composition',
                200,
                type === 'CONSUMABLE' ? 'e.g. Sterile, single use' : 'e.g. Paracetamol IP 650 mg',
              )}
            </Field>
            <Field
              className="col-4"
              label={
                <>
                  {type === 'CONSUMABLE' ? 'Size' : 'Strength'} {type === 'MEDICINE' ? req : null}
                </>
              }
              htmlFor="item-strength"
            >
              {text('strength', 40, type === 'CONSUMABLE' ? 'e.g. 5 ml, 20G, 7.5' : '')}
            </Field>
            <Field className="col-4" label="Dosage Form" htmlFor="item-form">
              {select('form', FORMS)}
            </Field>
          </>
        )}
        <Field className="col-4" label={general ? 'Group' : 'Category'} htmlFor="item-category">
          {select('category', general ? GENERAL_GROUPS : MEDICINE_CATEGORIES)}
        </Field>
        <Field
          className="col-4"
          label={
            <>
              {general ? 'Brand / maker' : 'Manufacturer'} {general ? null : req}
            </>
          }
          htmlFor="item-manufacturer"
        >
          {text('manufacturer', 100)}
        </Field>
        <div className="col-12 section-title mt-1">Units &amp; packing</div>
        <Field className="col-3" label="Unit" htmlFor="item-unit">
          {select('unit', UNITS)}
        </Field>
        <Field className="col-3" label="Pack Size" htmlFor="item-packSize">
          {text('packSize', 40, general ? '5 litre can' : '10 tablets/strip')}
        </Field>
        <Field className="col-3" label="Purchase Unit" htmlFor="item-purchaseUnit">
          {text('purchaseUnit', 40, 'Box (10 strips)')}
        </Field>
        <Field
          className="col-3"
          label="Unit Conversion"
          htmlFor="item-conversion"
          hint="Units per purchase unit"
        >
          <Input
            id="item-conversion"
            type="number"
            min="1"
            value={form.conversion}
            onChange={(e) => {
              set('conversion', Number(e.target.value));
            }}
          />
        </Field>
        <div className="col-12 section-title mt-1">Tax &amp; stock control</div>
        <Field className="col-3" label="HSN Code" htmlFor="item-hsnCode">
          {text('hsnCode', 8)}
        </Field>
        <Field className="col-3" label="GST %" htmlFor="item-gstPct">
          {select('gstPct', GST_RATES)}
        </Field>
        <Field className="col-3" label="Reorder Level" htmlFor="item-reorderLevel">
          <Input
            id="item-reorderLevel"
            type="number"
            min="0"
            value={form.reorderLevel}
            onChange={(e) => {
              set('reorderLevel', e.target.value);
            }}
          />
        </Field>
        <Field className="col-3" label="Minimum Stock" htmlFor="item-minStockLevel">
          <Input
            id="item-minStockLevel"
            type="number"
            min="0"
            value={form.minStockLevel}
            onChange={(e) => {
              set('minStockLevel', e.target.value);
            }}
          />
        </Field>
        {general ? null : (
          <>
            <Field className="col-8" label="Storage Instructions" htmlFor="item-storage">
              {text('storage', 80, 'Store below 25°C')}
            </Field>
            <Field className="col-4" label="Barcode (optional)" htmlFor="item-barcode">
              {text('barcode', 40)}
            </Field>
          </>
        )}
        <div className="col-12">
          <div className="ai-note">
            <Info aria-hidden="true" />
            <span>
              {general
                ? 'General items have no batch or expiry. They are never sold on the pharmacy bill — the store issues them to wards and departments on request.'
                : type === 'CONSUMABLE'
                  ? 'Consumables can be sold by the pharmacy and also requested by wards, the lab or any department. Expiry is optional on the receipt.'
                  : 'Batch number, expiry date, MRP and purchase rate are recorded per batch when stock is received — they are intentionally not part of the item list.'}
            </span>
          </div>
        </div>
      </form>
    </Modal>
  );
}
