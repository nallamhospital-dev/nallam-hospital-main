import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  ChevronLeft,
  ChevronRight,
  Package,
  Pencil,
  Pill,
  Plus,
  Search,
  Syringe,
} from 'lucide-react';
import { useState } from 'react';
import { hasPermission, useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { useDebouncedValue } from '@/shared/hooks/useDebouncedValue';
import { useToast } from '@/shared/hooks/useToast';
import { Alert } from '@/shared/ui/Alert';
import { Badge } from '@/shared/ui/Badge';
import { Button } from '@/shared/ui/Button';
import { ConfirmDialog } from '@/shared/ui/ConfirmDialog';
import { EmptyState } from '@/shared/ui/EmptyState';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import { ZoneCard, type ZoneIcon, type ZoneTone } from '@/shared/ui/ZoneCard';
import { sortParam, type SortState } from '@/shared/lib/sort';
import { SortableTh } from '@/shared/ui/SortableTh';
import {
  fetchItems,
  FORMS,
  GENERAL_GROUPS,
  ITEM_TYPE,
  ITEM_TYPES,
  ITEMS_KEY,
  MEDICINE_CATEGORIES,
  messageOf,
  setItemActive,
  type Item,
  type ItemFilter,
  type ItemType,
} from '../api';
import { ItemFormModal } from '../components/ItemFormModal';

const TYPE_ICON = { MEDICINE: Pill, CONSUMABLE: Syringe, GENERAL: Package } as const;

const ZONES: readonly [ItemType | '', ZoneIcon, ZoneTone, string, string][] = [
  ['', 'catalog', 'teal', 'All Items', 'Full catalog'],
  ['MEDICINE', 'medicines', 'navy', 'Medicines', 'Tablets, syrups, IV'],
  ['CONSUMABLE', 'consumables', 'ok', 'Consumables', 'Syringes, gloves, cotton'],
  ['GENERAL', 'general', 'neutral', 'General Items', 'Stationery, linen, cleaning'],
];

/** The server's own order when no sort is sent: item name A to Z, as in the demo. */
const DEFAULT_SORT: SortState = { key: 'item', dir: 'asc' };

const ITEM_COLUMNS: readonly [string, string, string?][] = [
  ['code', 'Code'],
  ['item', 'Item'],
  ['type', 'Type'],
  ['generic', 'Generic / Role'],
  ['strength', 'Strength / Size'],
  ['category', 'Category'],
  ['unit', 'Unit'],
  ['gst', 'GST %', 'ta-right'],
  ['reorder', 'Reorder', 'ta-right'],
  ['status', 'Status'],
];

/** Item List (demo medicines.js): the one catalog; stock and the cards view arrive with the Store. */
export function ItemListPage() {
  const me = useCurrentUser().data;
  const manage = hasPermission(me, 'medicine.manage');
  const [filter, setFilter] = useState<ItemFilter>({
    q: '',
    type: '',
    category: '',
    form: '',
    active: 'true',
    page: 0,
  });
  const [sort, setSort] = useState<SortState>(DEFAULT_SORT);
  const search = useDebouncedValue(filter.q, 250);
  const sortBy = sortParam(sort, DEFAULT_SORT);
  const effective: ItemFilter = { ...filter, q: search, ...(sortBy ? { sort: sortBy } : {}) };
  const query = useQuery({
    queryKey: [...ITEMS_KEY, effective],
    queryFn: ({ signal }) => fetchItems(effective, signal),
    placeholderData: keepPreviousData,
  });
  const [editing, setEditing] = useState<Item | 'new' | null>(null);
  const [toggling, setToggling] = useState<Item | null>(null);
  const change = (patch: Partial<ItemFilter>) => {
    setFilter((f) => ({ ...f, page: 0, ...patch }));
  };
  const data = query.data;
  const count = (t: ItemType | '') =>
    t
      ? (data?.activeByType[t] ?? 0)
      : ITEM_TYPES.reduce((n, x) => n + (data?.activeByType[x] ?? 0), 0);
  const pages = data ? Math.max(1, Math.ceil(data.total / data.size)) : 1;
  const categories = [
    ...new Set([...MEDICINE_CATEGORIES, ...GENERAL_GROUPS, ...(data?.categories ?? [])]),
  ];
  const forms = [...new Set([...FORMS, ...(data?.forms ?? [])])];

  return (
    <>
      <PageHeader
        subtitle={
          <>
            Everything the hospital buys, in one catalog. Each item’s type decides what Receive
            Stock asks for and where the item can go.{' '}
            {manage ? null : <span className="grn-pill is-neutral">Read-only</span>}
          </>
        }
        actions={
          manage ? (
            <Button
              variant="primary"
              onClick={() => {
                setEditing('new');
              }}
            >
              <Plus aria-hidden="true" />
              Add item
            </Button>
          ) : null
        }
      />
      <section className="inv-zones" aria-label="Catalog item types">
        {ZONES.map(([t, icon, tone, label, sub]) => (
          <ZoneCard
            key={label}
            icon={icon}
            tone={tone}
            label={label}
            value={
              <>
                {count(t)} <small>items</small>
              </>
            }
            sub={sub}
            active={filter.type === t}
            onSelect={() => {
              change({ type: t });
            }}
          />
        ))}
      </section>
      <section className="inv-workbench card">
        <div className="inv-seg-header">
          <div className="inv-seg-tabs" role="tablist" aria-label="Item type">
            {(['', ...ITEM_TYPES] as const).map((t) => (
              <button
                key={t || 'all'}
                type="button"
                role="tab"
                aria-selected={filter.type === t}
                className={filter.type === t ? 'inv-seg-tab active' : 'inv-seg-tab'}
                onClick={() => {
                  change({ type: t });
                }}
              >
                {t ? ITEM_TYPE[t].many : 'All'} <span className="inv-cnt">{count(t)}</span>
              </button>
            ))}
          </div>
        </div>
        <div className="toolbar inv-toolbar">
          <div className="search">
            <Search aria-hidden="true" />
            <input
              className="input"
              type="search"
              aria-label="Search items"
              placeholder="Search name, generic, code, maker…"
              value={filter.q}
              onChange={(e) => {
                change({ q: e.target.value });
              }}
            />
          </div>
          <select
            className="input"
            aria-label="Category"
            value={filter.category}
            onChange={(e) => {
              change({ category: e.target.value });
            }}
          >
            <option value="">All categories</option>
            {categories.map((c) => (
              <option key={c}>{c}</option>
            ))}
          </select>
          <select
            className="input"
            aria-label="Dosage form"
            value={filter.form}
            onChange={(e) => {
              change({ form: e.target.value });
            }}
          >
            <option value="">All forms</option>
            {forms.map((f) => (
              <option key={f}>{f}</option>
            ))}
          </select>
          <select
            className="input"
            aria-label="Status"
            value={filter.active}
            onChange={(e) => {
              change({ active: e.target.value as ItemFilter['active'] });
            }}
          >
            <option value="">Active &amp; inactive</option>
            <option value="true">Active only</option>
            <option value="false">Inactive only</option>
          </select>
        </div>
        {query.isError ? <Alert tone="danger">{messageOf(query.error)}</Alert> : null}
        {!data ? (
          query.isError ? null : (
            <Spinner dark />
          )
        ) : data.rows.length ? (
          <>
            <div className="table-scroll">
              <table className="table item-list">
                <thead>
                  <tr>
                    {ITEM_COLUMNS.map(([key, label, align]) => (
                      <SortableTh
                        key={key}
                        label={label}
                        sortKey={key}
                        sort={sort}
                        {...(align ? { className: align } : {})}
                        onSort={(next) => {
                          setSort(next);
                          change({});
                        }}
                      />
                    ))}
                    <th className="ta-right">Actions</th>
                  </tr>
                </thead>
                <tbody>
                  {data.rows.map((m) => {
                    const Icon = TYPE_ICON[m.itemType];
                    return (
                      <tr key={m.id}>
                        <td className="mono">{m.code}</td>
                        <td>
                          <div className="cell-main">{m.brandName}</div>
                          <div className="cell-sub">
                            {m.composition ?? m.packSize ?? m.genericName ?? ''}
                          </div>
                        </td>
                        <td>
                          <span className={`type-tag t-${m.itemType.toLowerCase()}`}>
                            <Icon aria-hidden="true" />
                            {ITEM_TYPE[m.itemType].label}
                          </span>
                        </td>
                        <td>{m.genericName ?? ''}</td>
                        <td>{m.strength ?? ''}</td>
                        <td>{m.category ?? ''}</td>
                        <td>
                          {m.unit}
                          <div className="cell-sub">{m.packSize ?? ''}</div>
                        </td>
                        <td className="ta-right">{Number(m.gstPct)}</td>
                        <td className="ta-right">{Number(m.reorderLevel)}</td>
                        <td>
                          {m.active ? (
                            <Badge tone="success">Active</Badge>
                          ) : (
                            <Badge tone="neutral">Inactive</Badge>
                          )}
                        </td>
                        <td className="ta-right">
                          {manage ? (
                            <div className="row-actions">
                              <Button
                                variant="ghost"
                                size="sm"
                                aria-label={`Edit ${m.brandName}`}
                                onClick={() => {
                                  setEditing(m);
                                }}
                              >
                                <Pencil aria-hidden="true" />
                              </Button>
                              <Button
                                variant="ghost"
                                size="sm"
                                onClick={() => {
                                  setToggling(m);
                                }}
                              >
                                {m.active ? 'Deactivate' : 'Activate'}
                              </Button>
                            </div>
                          ) : null}
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
            <div className="toolbar">
              <span className="muted small">
                {data.total} items · page {data.page + 1} of {pages}
              </span>
              <span className="spacer" />
              <Button
                size="sm"
                disabled={filter.page === 0}
                aria-label="Previous page"
                onClick={() => {
                  setFilter((f) => ({ ...f, page: f.page - 1 }));
                }}
              >
                <ChevronLeft aria-hidden="true" />
              </Button>
              <Button
                size="sm"
                disabled={filter.page + 1 >= pages}
                aria-label="Next page"
                onClick={() => {
                  setFilter((f) => ({ ...f, page: f.page + 1 }));
                }}
              >
                <ChevronRight aria-hidden="true" />
              </Button>
            </div>
          </>
        ) : (
          <EmptyState icon={Pill} title="No items found">
            {manage ? 'Change the filters, or add the item.' : 'Change the filters.'}
          </EmptyState>
        )}
      </section>
      {editing !== null ? (
        <ItemFormModal
          item={editing === 'new' ? null : editing}
          defaultType={filter.type || 'MEDICINE'}
          onClose={() => {
            setEditing(null);
          }}
        />
      ) : null}
      {toggling ? (
        <ToggleItem
          item={toggling}
          onDone={() => {
            setToggling(null);
          }}
        />
      ) : null}
    </>
  );
}

function ToggleItem({ item, onDone }: { item: Item; onDone: () => void }) {
  const queryClient = useQueryClient();
  const toast = useToast();
  const on = !item.active;
  const toggle = useMutation({
    mutationFn: () => setItemActive(item, on),
    onSuccess: () => {
      toast(`${item.brandName} ${on ? 'activated' : 'deactivated'}.`, 'success');
      void queryClient.invalidateQueries({ queryKey: ITEMS_KEY });
      onDone();
    },
  });
  return (
    <ConfirmDialog
      title={`${on ? 'Activate' : 'Deactivate'} ${item.brandName}?`}
      message={
        on
          ? 'The item will be available for new stock receipts again.'
          : 'Inactive items cannot be added to new stock receipts. Their history is kept.'
      }
      confirmLabel={on ? 'Activate' : 'Deactivate'}
      tone={on ? 'primary' : 'danger'}
      busy={toggle.isPending}
      error={toggle.isError ? messageOf(toggle.error) : undefined}
      onConfirm={() => {
        toggle.mutate();
      }}
      onCancel={onDone}
    />
  );
}
