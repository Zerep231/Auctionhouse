# zauctionhouse 1.5.0 · Paper 26.x / Java 25

[Bản duyệt, hướng dẫn cài đặt và kiểm thử](plugin_src/AuctionHouse-Survival-v1-src/README.md) · [Mã nguồn](plugin_src/AuctionHouse-Survival-v1-src/)

Các JAR 1.2.x và 1.4.0 trong kho là bản cũ. Để build bản mới hãy chạy `mvn clean package` trong thư mục `plugin_src/AuctionHouse-Survival-v1-src` với JDK 25.

## Tài liệu lịch sử 1.2.x

<details><summary>Xem bản cũ</summary>

# zauctionhouse

Plugin nhà đấu giá GUI-first cho Paper 1.21+, sử dụng khoáng sản vanilla (Diamond, Emerald, …) làm đơn vị tiền tệ — không cần Economy plugin.

---

## Mục lục

- [Yêu cầu](#yêu-cầu)
- [Cài đặt](#cài-đặt)
- [Hướng dẫn sử dụng](#hướng-dẫn-sử-dụng)
  - [Đăng bán item](#đăng-bán-item)
  - [Mua item](#mua-item)
  - [Quản lý listing của mình](#quản-lý-listing-của-mình)
  - [Nhận đồ / tiền](#nhận-đồ--tiền)
- [Lệnh](#lệnh)
- [Quyền (Permissions)](#quyền-permissions)
- [Cấu hình](#cấu-hình)
  - [config.yml](#configyml)
  - [currencies.yml](#currenciesyml)
  - [blacklist.yml](#blacklistyml)
  - [gui.yml](#guiyml)
- [Ngôn ngữ](#ngôn-ngữ)
- [Database](#database)
- [Changelog](#changelog)

---

## Yêu cầu

| Thành phần | Phiên bản |
|---|---|
| Paper (hoặc fork tương thích) | 1.21 trở lên |
| Java | 17 trở lên |
| Vault / Economy plugin | ❌ Không cần |

> Plugin **không** cần Vault hay bất kỳ Economy plugin nào. Tiền tệ là khoáng sản thật trong túi đồ người chơi.

---

## Cài đặt

1. Tải file `zauctionhouse-<version>.jar` từ [Releases](https://github.com/Zerep231/Auctionhouse/releases).
2. Bỏ vào thư mục `plugins/` của server.
3. Khởi động / restart server.
4. Chỉnh sửa các file trong `plugins/zauctionhouse/` nếu cần (xem phần Cấu hình).
5. Dùng `/ah reload` để áp dụng thay đổi mà không cần restart.

---

## Hướng dẫn sử dụng

### Đăng bán item

```
/ah sell   (hoặc chỉ /ah rồi bấm nút Sell)
```

**Quy trình 4 bước — toàn bộ qua GUI:**

```
[1] Đặt item          [2] Chọn khoáng sản      [3] Chọn giá           [4] Xác nhận
─────────────────     ─────────────────────     ─────────────────     ─────────────────
Đặt item muốn bán     Chọn loại tiền tệ:        Dùng các nút:         Kiểm tra lại
vào ô giữa GUI.       Diamond / Emerald /        -64  -10  -1          thông tin rồi
Bấm "Tiếp tục"        Gold / Iron / Coal /       [GIÁ HIỆN TẠI]        bấm "Xác nhận
khi sẵn sàng.         Netherite. Bấm tiếp.       +1  +10  +64          đăng bán".
```

- Item sẽ được giữ **48 giờ** (mặc định). Nếu không ai mua, vào `/ah mine` để hủy và lấy lại.
- Mỗi lần đăng bán có **cooldown 15 giây** (mặc định).
- Item trong `blacklist.yml` sẽ bị từ chối.

---

### Mua item

```
/ah   →   chọn item trong danh sách   →   bấm "MUA"
```

- Khoáng sản được trừ **thẳng từ túi đồ** người mua.
- Nếu túi đầy, item được đưa vào **hộp nhận đồ** (`/claim`).
- Người bán nhận khoáng sản qua hộp nhận đồ, cũng dùng `/claim` để lấy.

---

### Quản lý listing của mình

```
/ah mine
```

| Hành động | Cách làm |
|---|---|
| Xem các listing đang bán | `/ah mine` |
| Hủy một listing | Mở `/ah mine` → click item → bấm **"Hủy listing"** |
| Xem chi tiết (giá, thời gian còn lại) | Click vào item trong `/ah mine` |

---

### Nhận đồ / tiền

```
/claim        → mở GUI hộp nhận đồ
/claim all    → nhận tất cả chỉ bằng 1 lệnh
```

Hộp nhận đồ chứa:
- **Item** bạn mua (khi túi đầy lúc mua) hoặc item hủy listing.
- **Khoáng sản** bạn nhận được sau khi ai đó mua hàng của bạn.

---

## Lệnh

### Lệnh người chơi

| Lệnh | Mô tả | Quyền |
|---|---|---|
| `/ah` | Mở giao diện nhà đấu giá | `auctionhouse.use` |
| `/ah sell` | Bỏ qua Browse, vào thẳng màn hình đăng bán | `auctionhouse.sell` |
| `/ah mine` | Xem các listing đang bán của mình | `auctionhouse.mine` |
| `/ah claim` | Mở hộp nhận đồ | `auctionhouse.claim` |
| `/claim` | Mở hộp nhận đồ (lệnh tắt) | `auctionhouse.claim` |
| `/claim all` | Nhận tất cả trong hộp cùng lúc | `auctionhouse.claimall` |

> Alias của `/ah`: `/auction`, `/auctionhouse`, `/zah`

---

### Lệnh Admin / OP

| Lệnh | Mô tả | Quyền |
|---|---|---|
| `/ah admin` | Mở panel quản trị (GUI) | `auctionhouse.admin` |
| `/ah reload` | Tải lại toàn bộ config, lang, currencies | `auctionhouse.reload` |
| `/ah backup` | Sao lưu database ngay lập tức | `auctionhouse.backup` |
| `/ah cleanup` | Xóa các listing đã hết hạn khỏi database | `auctionhouse.cleanup` |
| `/ah stats` | Xem thống kê (số listing, deliveries, loại DB) | `auctionhouse.admin` |
| `/ah inspect <player>` | Xem lịch sử giao dịch của một người chơi | `auctionhouse.inspect` |

**Panel Admin (`/ah admin`) gồm các nút:**

| Nút | Chức năng |
|---|---|
| Reload | Reload config |
| Stats | Xem thống kê nhanh |
| Backup | Backup DB |
| Cleanup | Dọn listing hết hạn |
| Cache | Xem / xóa cache |
| Debug | Bật / tắt debug mode |
| Inspect | Tra cứu người chơi |
| Reload DB | Kết nối lại database |
| Migrate | Di chuyển dữ liệu giữa SQLite ↔ MySQL |

---

## Quyền (Permissions)

| Permission | Mô tả | Mặc định |
|---|---|---|
| `auctionhouse.use` | Mở `/ah` | Tất cả |
| `auctionhouse.sell` | Đăng bán item | Tất cả |
| `auctionhouse.buy` | Mua item | Tất cả |
| `auctionhouse.mine` | Xem listing của mình | Tất cả |
| `auctionhouse.claim` | Mở hộp nhận đồ | Tất cả |
| `auctionhouse.claimall` | `/claim all` | Tất cả |
| `auctionhouse.admin` | Mở panel Admin | OP |
| `auctionhouse.reload` | `/ah reload` | OP |
| `auctionhouse.backup` | `/ah backup` | OP |
| `auctionhouse.cleanup` | `/ah cleanup` | OP |
| `auctionhouse.inspect` | `/ah inspect <player>` | OP |
| `auctionhouse.debug` | Bật/tắt debug mode | OP |
| `auctionhouse.bypass.cooldown` | Bỏ qua cooldown đăng bán | OP |
| `auctionhouse.bypass.blacklist` | Bán item trong blacklist | OP |
| `auctionhouse.bypass.limit` | Bỏ qua giới hạn số listing | OP |

---

## Cấu hình

### config.yml

```yaml
language: vi_VN               # vi_VN hoặc en_US (đặt file lang/<code>.yml)
page-size: 21                 # Số item mỗi trang trong Browse
listing-expire-hours: 48      # Item tự hết hạn sau bao nhiêu giờ
sell-cooldown-seconds: 15     # Giây chờ giữa 2 lần đăng bán

database:
  type: sqlite                # "sqlite" hoặc "mysql"
  sqlite-file: data.db
  mysql:
    host: localhost
    port: 3306
    database: auctionhouse
    username: root
    password: ""
    use-ssl: false

gui:
  sell-max-price: 2147483647  # Giá tối đa cho phép

sounds:
  click: UI_BUTTON_CLICK
  success: ENTITY_EXPERIENCE_ORB_PICKUP
  error: ENTITY_VILLAGER_NO
  confirm: ENTITY_VILLAGER_YES
```

---

### currencies.yml

Định nghĩa các loại khoáng sản dùng làm tiền tệ. Thêm / bỏ bất kỳ loại nào.

```yaml
currencies:
  - id: diamond
    material: DIAMOND
    name: "&bDiamond"
  - id: emerald
    material: EMERALD
    name: "&aEmerald"
  - id: gold
    material: GOLD_INGOT
    name: "&6Gold Ingot"
  - id: iron
    material: IRON_INGOT
    name: "&fIron Ingot"
  - id: coal
    material: COAL
    name: "&8Coal"
  - id: netherite
    material: NETHERITE_INGOT
    name: "&7Netherite"
```

> `material` phải là tên Material hợp lệ của Bukkit (viết hoa, ví dụ `DIAMOND_BLOCK`).

---

### blacklist.yml

Danh sách các item **không được phép** đăng bán.

```yaml
materials:
  - BEDROCK
  - COMMAND_BLOCK
  - BARRIER
  - END_PORTAL_FRAME
```

> OP có `auctionhouse.bypass.blacklist` sẽ vượt qua danh sách này.

---

### gui.yml

Tùy chỉnh tiêu đề GUI và vị trí slot. Không cần chỉnh nếu dùng layout mặc định.

```yaml
titles:
  browse: "&8Auction House"
  sell-price: "&8Sell - Choose Price"
  # ... (các màn hình khác)

slots:
  price:
    down-64: 18   # Nút -64
    down-10: 19   # Nút -10
    down-1:  21   # Nút -1
    display: 22   # Hiển thị giá hiện tại
    up-1:    23   # Nút +1
    up-10:   25   # Nút +10
    up-64:   26   # Nút +64
    back:    45
    confirm: 53
```

---

## Ngôn ngữ

Đặt `language: vi_VN` hoặc `language: en_US` trong `config.yml`.

File ngôn ngữ nằm ở: `plugins/zauctionhouse/lang/<code>.yml`

Để thêm ngôn ngữ mới: tạo file `lang/xx_XX.yml` theo cấu trúc của `vi_VN.yml`, sau đó đặt `language: xx_XX` trong config.

---

## Database

### SQLite (mặc định)
Không cần cấu hình thêm. Dữ liệu lưu tại `plugins/zauctionhouse/data.db`.

### MySQL
```yaml
database:
  type: mysql
  mysql:
    host: 127.0.0.1
    port: 3306
    database: auctionhouse
    username: ah_user
    password: "mật_khẩu"
    use-ssl: false
```

### Di chuyển dữ liệu
Dùng nút **Migrate** trong `/ah admin` để chuyển dữ liệu giữa SQLite và MySQL.

---

## Changelog

### v1.2.2
- Thêm nút **-64** và **+64** vào GUI chọn giá bán.

### v1.2.1
- Thêm nút **+64** vào GUI chọn giá bán.

### v1.2.0
- Đổi tên plugin thành `zauctionhouse`.
- Thêm alias `/zah`.
- Thay toàn bộ API deprecated (`ChatColor`, `setDisplayName`, `setLore`) sang Adventure Component API — tương thích Paper 1.21+/1.26.2+.
- Fix race condition với `ConcurrentHashMap` cho sessions.
- Thêm null guard cho `ItemMeta` và `delivery.item()`.
- Tách `returnSellItem()` thành helper dùng chung.

### v1.1.0
- Tối ưu jar: strip SQLite natives thừa, MySQL không có Protobuf.
- Giảm dung lượng jar từ ~8 MB xuống ~4.9 MB.


</details>
