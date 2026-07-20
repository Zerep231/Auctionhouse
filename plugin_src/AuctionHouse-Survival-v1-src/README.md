# zauctionhouse

> Nhà đấu giá GUI-first cho Paper 1.21+ · Tiền tệ là khoáng sản Vanilla · Không cần Vault

---

## Tính năng

| Tính năng | Chi tiết |
|---|---|
| Giao diện GUI | Toàn bộ thao tác qua inventory, không gõ lệnh phức tạp |
| Tiền tệ khoáng sản | Cấu hình bất kỳ `Material` làm tiền (Diamond, Emerald, …) |
| Browse / Mua | Duyệt listing theo trang, xem preview trước khi mua |
| Đăng bán | Chọn item → chọn tiền tệ → đặt giá → xác nhận |
| My Listings | Quản lý, huỷ listing của mình |
| Claim Box | Nhận item đã mua / tiền đã bán / item hết hạn |
| Hết hạn tự động | Task chạy nền mỗi phút, trả item hết hạn về Claim Box |
| Ngôn ngữ | `vi_VN` (mặc định) · `en_US` · thêm file `lang/xx_XX.yml` |
| Database | SQLite (mặc định, zero-config) hoặc MySQL |
| Admin GUI | Reload · Stats · Backup · Cleanup · Debug · Inspect |

---

## Yêu cầu

| | Phiên bản |
|---|---|
| Paper | **1.21+** (đã test trên 1.26.2) |
| Java | **21+** |
| Không cần | Vault, ProtocolLib, PlaceholderAPI |

---

## Cài đặt

1. Tải `zauctionhouse-1.2.0.jar` từ [Releases](../../releases).
2. Bỏ vào thư mục `plugins/` của server.
3. Khởi động server lần đầu → plugin tạo thư mục `plugins/zauctionhouse/`.
4. Chỉnh `config.yml` nếu cần (xem bên dưới).
5. `/ah reload` hoặc restart để áp dụng.

---

## Cấu hình nhanh (`config.yml`)

```yaml
language: vi_VN          # hoặc en_US

database:
  type: sqlite            # sqlite | mysql
  sqlite-file: data.db
  mysql:
    host: localhost
    port: 3306
    database: zauctionhouse
    username: root
    password: ""
    use-ssl: false

listing-expire-hours: 48  # listing hết hạn sau bao nhiêu giờ
sell-cooldown-seconds: 15 # thời gian chờ giữa 2 lần đăng bán
page-size: 21             # số listing mỗi trang

sounds:
  click:   UI_BUTTON_CLICK
  success: ENTITY_PLAYER_LEVELUP
  error:   BLOCK_ANVIL_PLACE
```

---

## Lệnh

| Lệnh | Quyền | Mô tả |
|---|---|---|
| `/ah` | `auctionhouse.use` | Mở giao diện Browse |
| `/ah sell` | `auctionhouse.sell` | Đăng bán item đang cầm |
| `/ah mine` | `auctionhouse.mine` | Xem listing của mình |
| `/ah claim` | `auctionhouse.claim` | Mở Claim Box |
| `/ah stats` | op | Thống kê database |
| `/ah reload` | `auctionhouse.reload` | Reload config & lang |
| `/ah backup` | `auctionhouse.backup` | Sao lưu SQLite |
| `/ah cleanup` | `auctionhouse.cleanup` | Xoá listing cũ |
| `/ah inspect <player>` | `auctionhouse.inspect` | Xem listing của player |
| `/claim [all]` | `auctionhouse.claim` | Nhận giao hàng (all = nhận hết) |

Alias: `/auction`, `/auctionhouse`, `/zah`

---

## Quyền

| Quyền | Mặc định | Mô tả |
|---|---|---|
| `auctionhouse.use` | true | Mở /ah |
| `auctionhouse.sell` | true | Đăng bán |
| `auctionhouse.buy` | true | Mua |
| `auctionhouse.mine` | true | Xem listing của mình |
| `auctionhouse.claim` | true | Nhận giao hàng |
| `auctionhouse.admin` | op | Panel Admin |
| `auctionhouse.reload` | op | Reload |
| `auctionhouse.bypass.cooldown` | op | Bỏ qua cooldown |
| `auctionhouse.bypass.blacklist` | op | Bán item bị blacklist |
| `auctionhouse.bypass.limit` | op | Bỏ qua giới hạn listing |

---

## Cấu hình tiền tệ (`currencies.yml`)

```yaml
currencies:
  diamond:
    name: "&bDiamond"
    material: DIAMOND
  emerald:
    name: "&aEmerald"
    material: EMERALD
  gold:
    name: "&6Gold Ingot"
    material: GOLD_INGOT
```

---

## Cấu hình Blacklist (`blacklist.yml`)

```yaml
blacklisted:
  - BEDROCK
  - BARRIER
  - COMMAND_BLOCK
```

---

## Báo cáo lỗi & thay đổi

Xem [CHANGELOG](#changelog) bên dưới hoặc tạo Issue trên GitHub.

---

## CHANGELOG

### v1.2.0
- **Đổi tên** plugin → `zauctionhouse`
- **Tương thích Paper 1.21+ / 1.26.2**: toàn bộ API deprecated được thay thế
  - `ChatColor` → Adventure `LegacyComponentSerializer`
  - `meta.setDisplayName(String)` → `meta.displayName(Component)`
  - `meta.setLore(List<String>)` → `meta.lore(List<Component>)`
  - `Bukkit.createInventory(…, String)` → `Bukkit.createInventory(…, Component)`
  - `player.sendMessage(String)` → `player.sendMessage(Component)`
- **Lore không bị in nghiêng** — tất cả Component lore đặt `ITALIC = false`
- **Thread-safety**: `sessions` map đổi sang `ConcurrentHashMap`
- **Null-safety**: thêm guard `meta != null` và `delivery.item() != null`
- **Sound log**: thay vì im lặng, ghi warning khi tên Sound không hợp lệ
- **returnSellItem** tách thành helper tránh duplicate code

### v1.1.0
- Tối ưu jar: 18 MB → 4.9 MB (−73%)
- SQLite JDBC: chỉ giữ native Linux x86_64 + aarch64
- MySQL: downgrade 9.0 → 8.0.33 (bỏ Protobuf dependency)
- Strip MySQL X-Protocol classes

### v1.0.0
- Ra mắt
