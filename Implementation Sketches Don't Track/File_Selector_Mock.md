Bro, yes, absolutely possible. In fact, I think your current UI has one major design problem: file selection, folder selection, and the selected-file queue feel like separate interfaces rather than one unified system.

The redesign above uses a single selection interface.

### 1\. The unified design

The core idea is:

One screen. One selection system. Two item types.

* Files and folders appear in the same list.

* Each item has its own selection checkbox.

* Folders can be opened OR selected.

* Files can be selected individually.

* Multiple files and folders can be selected together.

### 2\. How the interaction should work

| Action               | Behaviour                 |
| -------------------- | ------------------------- |
| Tap file             | Select/deselect           |
| Tap folder name/icon | Open folder               |
| Tap folder checkbox  | Select entire folder      |
| Long press folder    | Optional selection mode   |
| Select All           | Select all eligible items |
| Clear                | Clear entire selection    |
| Add Folder           | Browse and select folders |
| Done (N)             | Confirm selection         |

### 3\. Important improvements

![MaterialFiles Material Design file manager for @codeKK AndroidOpen Source Website](https://images.openai.com/static-rsc-4/1_g2fDK5OKdLKnuboAVunMd4elxdKzXgiHymQRr05ycXFEi6Ixu_8jdZXxtG_AGium4OaYn9UUdl2FojSAN2xAH3ImP83LIxDHelJdj5XitXP5Pes-__GzW8De5j6HzBpx2mYRgGoV4viQoz9fF1jcqvblhcwiXay53ko2nl0kiigy_8Hp30g36Xs69sVGVN?purpose=fullsize)

A. Unified item cards

Use the same row height, icon container, typography, spacing and checkbox placement for files and folders.

![File Picker designs, themes, templates and downloadable graphic elements on Dribbble](https://images.openai.com/static-rsc-4/rK7QwLKJpq8-S9C4up6oIozkxhxAyt2e42lf7EiPqq2gF4JtKTzGFanotMMT7W92j5Q4eDvqXEaevoWCHzZqouPK16shBaRl1laM8f4DGUYbNCrW8DREcak3_4kdD4-za5HEKvbvNueV7hITFqe703-soRNV1GCTusGOC3YAfGssHhWBq7frbzV4va0g17g7?purpose=fullsize)

B. Persistent bottom action bar

Keep Add Folder, Clear and Done visible. Show the live selection count.

![Photo picker should use more standard Android interface · Issue #10170 · signalapp/Signal-Android · GitHub](https://images.openai.com/static-rsc-4/HxDKLbEFZnHkToc4K8heymm1S0TT7-JtVVAkNOaR3jrp6945WybB6yeFU6p93bVC4zIs42URY27-nb8iUO27PlTFk-k0R_cPi1MWgVWty9FerU7IO4MSDFBX0hlhuy-ICHmi8FD6P-doUqvDSsooqaYvA_Mol4fJYzTdxAj5bczGHAMWuJtmudwp04KKOXN9?purpose=fullsize)

C. Smart filtering

All, Files and Folders tabs should filter the same underlying list, not launch separate selection experiences.

### 4\. One important technical decision

Folder selection needs clearly defined semantics.

For example, selecting `BioZ-Edge/` should either:

* Include the folder and its contents recursively.

* Include only the folder itself.

For an app like tHis, I'd recommend recursive folder selection if your application supports it.

Also, show a clear indication when a folder is selected, even if its contents aren't individually visible.

### 5\. My recommended architecture

```text
FilePickerScreen
│
├── TopBar
│   ├── Close
│   └── Select All
│
├── SearchBar
│
├── FilterTabs
│   ├── All
│   ├── Files
│   └── Folders
│
├── UnifiedFileList
│   ├── FolderItem
│   └── FileItem
│
└── PersistentSelectionBar
    ├── Add Folder
    ├── Clear
    └── Done (count)
```

Crucially: Maintain one shared selection state, rather than separate file-selection and folder-selection states.

### My final recommendation

I'd take this further than the mockup:

* Remove the separate floating file/folder selection controls.

* Make every item use one consistent component.

* Support mixed selection (3 files + 2 folders, for example).

* Add breadcrumb navigation when entering folders.

* Keep the bottom action bar persistent.

* Show selected items in a collapsible selection summary if the queue becomes large.

One question about your intended behaviour: When a user selects a folder, should BioZ-Edge automatically include every file and subfolder inside it, or should it select only that folder as a single item?

That decision affects the entire selection architecture.
