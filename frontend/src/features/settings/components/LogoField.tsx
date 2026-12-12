import { BrandMark } from '@/shared/ui/BrandMark';

/**
 * The demo's Hospital Logo field, shown but not changeable: the logo ships with the app (D-038),
 * so no one can replace it with an unapproved or unsafe image.
 */
export function LogoField() {
  return (
    <div className="field col-12">
      <label>Hospital Logo</label>
      <div className="logo-preview logo-preview-wide">
        <BrandMark variant="full" />
      </div>
      <span className="field-hint">
        The approved hospital logo. It appears on the sign-in page, in the menu and on printed
        documents, and is changed only with a new release of the system.
      </span>
    </div>
  );
}
