# UI conventions

Behaviour that every page of EveAssist follows, so the same thing works the same way everywhere. Each rule says what it is,
why, and where it lives in the code.

## Text boxes

Status: **agreed** with the developer (2026-11-10).

- **Every text or search box says `autocomplete`.** Without it the browser offers earlier entries in a dropdown that opens
  over the page, which hid the text under the "Name of a new plan" box. Boxes whose earlier values are never worth recalling,
  which is all of them today (names of new things, searches), say `autocomplete="off"`. A box where recalling a value would
  help would say what it is instead (`name`, `email`).
- A test (`TemplateInputsTest`) fails when a text or search box in a template has no `autocomplete`, so a new box cannot
  slip through. Boxes of other types (hidden, checkbox, number, buttons) and boxes made by a fragment are not checked.

## Switches

Status: **agreed** with the developer (2026-11-10).

- **An on/off switch is a DaisyUI `toggle` with `toggle-primary`**, so it is grey when off and blue when on. The plan list's
  "Show archived plans" switch had no colour and stayed grey either way, which looked different from the switches on the
  Characters and Inventory pages. Use `toggle-sm` where the switch sits in a row of small controls.
- Where it lives: `characters/list.html`, `inventory/list.html`, `plans/list.html`. Nothing checks this yet, so a new switch
  has to follow it by hand.

## Search boxes that refresh a list

Status: **agreed** with the developer (2026-11-10), after typing in the Inventory search made the list refresh while still
typing and the focus jump.

- **A pause of 2 seconds.** A search box applies what is typed after 2 seconds without a key. It never refreshes the list
  under the hands while someone is still thinking or typing. **Enter, and leaving the field, apply at once** (Enter sends
  the `search` event, and leaving the field sends the form's own `change`).
- **The address follows, without crowding the history.** Typing in a search box that is part of the page's address
  *replaces* the current history entry (`hx-replace-url`), so the back button does not step through every search term.
  Choosing a value from a list (a filter) still *pushes* an entry. The address stays shareable and reloadable.
- **Never swap the box being typed in.** The answer replaces the list under the box (`hx-target` and `hx-select`), and the
  box itself is left alone. Replacing it breaks three ways in htmx 4: a focused box that is removed loses focus; it fires
  `change` as it is removed, which a form that listens for `change` turns into a second whole-form request; and, if it has
  an id, htmx copies the old element's attributes onto the new one for CSS transitions, which resets the typed text to the
  old `value` attribute. All three were seen in the Add filter list (2026-11-10).
- **An id on every search box**, so a label, a test or a script can find it.
- **Use the fragment, do not write the attributes by hand.** `templates/fragments/search-input.html` (`field(...)`) holds the
  pause, the trigger and the rules above in one place. Both Inventory search boxes use it. A new search box that refreshes a
  list uses it too, and a change of the agreed behaviour is a change to that one file.

Not covered by these rules: a typeahead that offers suggestions to pick **one** thing from, such as the product search in the
plan editor. It has no address and wants quicker suggestions, so it keeps its short pause (250 ms) until it is decided
whether it should follow the same rule. The facility page's solar system search is one too (2026-12-03), and the developer
asked that it work from the keyboard: **Down** goes from the box to the first match, Up and Down move along the list, and
**Enter** picks one; Enter in the box picks the first match and never sends the form around it (`app.js`, tested in
`FacilityBrowserIT`).

### Later: a user preference

When user settings exist, offer a choice between **as you type** (the pause above) and **when I leave the field** (no pause:
only Enter or leaving the field applies). The fragment is the one place that changes. A shared place for user settings would
also serve the choice of a colour for each character (issue #17).

### How it was checked

`InventoryBrowserIT` types slowly in a real browser and checks that nothing applies within a second of the last key, that
the list and address then change, that focus and the caret stay, that the history does not grow, that Enter applies at once,
and that the Add filter list keeps focus, caret and text while its list is refreshed.

## Opening and closing

Decided with the developer on 2026-11-26.

- **One triangle** for everything that opens and closes, on a section or a table row: `templates/fragments/chevron.html`, a triangle **in a circle in the accent colour** (`.chevron` in `app.css`). It turns when
  its `<details>` is open, or when it carries `data-open`. A menu's own arrow (a dropdown such as *Actions*) is not this.
- **A page of sections** uses `<details data-section="name">`: what the user opens or closes is kept in the browser, and put back after an htmx edit draws a section again. A header says how much is inside, so a
  closed section still tells something.
- **Open at first:** a project shows its Products and anything with a warning; a plan shows its Products only.

## Waiting

An action that can wait on ESI says so: a form with `data-busy` gets a **wait cursor**, its choices **disabled** (those of its `data-busy-group`) and a spinner on the chosen one, and a second submit is dropped. It is
used for **adding a product** (plan, try-a-plan, project), **costing** a project (also *Create and cost*), **taking the market price again** and **refreshing the contracts**.

## Where the user is

Decided with the developer on 2026-11-26, from [the mockup](../mockups/navigation-and-project-header.html).

- **The menu** marks the page's area: the entry's text and underline in the **area's colour**, with a tint (`PageArea` tells the layout the area from the address; the colours are in `app.css`). Plans are blue,
  projects the accent colour, market analysis orange, facilities and blueprint copies violet, inventory and blueprints green, characters pink. Colour is never the only sign: the entry is also bold, underlined and marked as the current page.
- **The title** has a stripe in that colour, and the pages of a plan or a project say **Plan** or **Project** above it, because the two look alike.
- **A project's header stays in view** (not on a narrow screen): name, delivered cost and quote (dimmed when out of date), state, *Archive* and *Delete*, the action that moves it on (*Cost it*, *Cost it again* or *New version*),
  one line for the costing's state, and what went wrong with the last change. It replaces the banners that appeared and went.
- **A save keeps the place** on a project's page (`data-keep-place`), instead of going to the top of the page or of the saved section.

## Long lists

Decided with the developer on 2026-11-26, from [the mockup](../mockups/list-headers.html). **Inventory** and **Blueprints**:

- **Deep in the list**, the **whole filter**, the **count with its actions** and the **column headings** stay in view (`data-list-page`, `.list-filter`, `.list-head`).
- **Only on a window at least 1024 px wide**, and the headings only where the table fits without scrolling sideways. Narrower, everything scrolls as before.
- **A change of the filter, tech level or sort** brings someone far down the list to the **new list's start**. *Show more*, a refresh and opening a row leave the page where it is.
- **The choices of a filter column** (inventory's *Add filter*), opened **deep in the list**, lie over the rows, below the count, so the header does not grow. Opened at the top of the page they push the list
  down, so that no row is covered.

## Asking before something is removed

Issues #23 and #21, built 2026-11-26.

- Anything that removes something **asks first**, with `fragments/confirm.html`: a **green Cancel that has the focus** when the question opens, so that Enter removes nothing, beside the button that does it
  (red). Cancel closes the question and gives the focus back to what opened it. `ConfirmationTemplatesTest` fails on a red submit button written by hand.
- **Deleting the account** asks on a page of its own: *Keep my account* is green and focused, and the delete button is **disabled until the box is ticked**. The server still refuses without the box.


## Messages

Decided with the developer on 2026-12-04 (issue #14).

- **Every message can be closed.** A message is a daisyUI `alert`: a banner on a page, or the error toast. Each has the shared close
  button of `templates/fragments/dismiss.html` as its last direct child, a `✕` in its top right corner labelled "Close". If a message sets
  its words with `th:text`, they go in a `<span>`, or `th:text` would replace the button. `TemplateMessagesTest` checks that every alert in a
  template has a close button.
- **Closing takes the message away for this page view.** A message about a state (a result out of date, no facility, no feature on) comes back
  on the next load, as long as the state is true.
- **A message that the page address carries leaves the address too.** Such a message names its parameters in `data-dismiss-params` (the home
  page's `?deleted=`, and `?linking=`, `?removed` and `?dropped` on Characters), and closing it takes them out with `history.replaceState`, so a
  reload does not bring it back. Messages sent as flash attributes need nothing: a reload does not repeat them.
- **The error toast is hidden, not removed** (`data-dismiss-keep`), since the page shows it again for the next error. It still hides by itself
  after 8 seconds.
