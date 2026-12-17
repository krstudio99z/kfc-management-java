package kfc.dao;

import kfc.database;
import kfc.service.KhoService;
import kfc.service.PhienQuanLy;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.text.DecimalFormat;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class HoaDonDAO {
    public static class MatHang {
        public final String maMon;
        public final int soLuong;
        public final BigDecimal giaHienThi;
        public MatHang(String maMon, int soLuong, BigDecimal giaHienThi) {
            this.maMon = maMon; this.soLuong = soLuong; this.giaHienThi = giaHienThi;
        }
    }
    private static class DongDon {
        String ma, ten;
        int soLuong;
        BigDecimal gia;
        DongDon(String ma, String ten, int soLuong, BigDecimal gia) {
            this.ma = ma; this.ten = ten; this.soLuong = soLuong; this.gia = gia;
        }
    }

    /** Tao hoa don, chi tiet va tru kho cung giao dich; tranh ban vuot ton kho. */
    public int datHang(List<MatHang> gio) throws SQLException {
        return datHang(gio, "TIEN_MAT", "", false);
    }

    public int datHang(List<MatHang> gio, String method, String phone, boolean takeaway) throws SQLException {
        return datHang(gio, method, phone, takeaway, null, null);
    }

    /** Dat mon va xac nhan thanh toan tu dong trong cung mot giao dich. */
    public int datHang(List<MatHang> gio, String method, String phone, boolean takeaway,
                       BigDecimal tienNhan, String maGiaoDich) throws SQLException {
        if (!java.util.Arrays.asList("TIEN_MAT", "CHUYEN_KHOAN").contains(method))
            throw new SQLException("Phương thức không hợp lệ");
        if (gio == null || gio.isEmpty()) throw new SQLException("Giỏ hàng trống");
        try (Connection c = database.getConnection()) {
            c.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
            c.setAutoCommit(false);
            try {
                String actor = PhienQuanLy.daDangNhap() ? PhienQuanLy.taiKhoan() : "KHACH";
                try (PreparedStatement p = c.prepareStatement("SET @kfc_actor=?")) {
                    p.setString(1, actor);
                    p.execute();
                }
                KhoService.khoaKho(c);
                if (phone != null && !phone.isEmpty()) {
                    try (PreparedStatement p = c.prepareStatement("SELECT MaKH FROM khach_hang WHERE SDT=?")) {
                        p.setString(1, phone);
                        try (ResultSet r = p.executeQuery()) {
                            if (!r.next()) throw new SQLException("SĐT chưa đăng ký thành viên; bỏ trống hoặc đăng ký tại thu ngân");
                        }
                    }
                }
                List<DongDon> ds = new ArrayList<>();
                Map<String, BigDecimal> canDung = new LinkedHashMap<>();
                BigDecimal tong = BigDecimal.ZERO;
                String sqlMon = "SELECT TenMon,Gia,TrangThai,ChoPhepBan FROM monan WHERE MaMon=? FOR UPDATE";
                String sqlCt = "SELECT MaNL,DinhLuong FROM cong_thuc_mon WHERE MaMon=? ORDER BY MaNL";
                try (PreparedStatement pMon = c.prepareStatement(sqlMon);
                     PreparedStatement pCt = c.prepareStatement(sqlCt)) {
                    for (MatHang h : gio) {
                        if (h.maMon == null || h.soLuong <= 0 || h.soLuong > 999 || h.giaHienThi == null)
                            throw new SQLException("Dữ liệu món ăn không hợp lệ");
                        pMon.setString(1, h.maMon);
                        String ten;
                        BigDecimal gia;
                        try (ResultSet r = pMon.executeQuery()) {
                            if (!r.next()) throw new SQLException("Mã món không tồn tại: " + h.maMon);
                            ten = r.getString("TenMon");
                            gia = r.getBigDecimal("Gia");
                            if (!r.getBoolean("TrangThai") || !r.getBoolean("ChoPhepBan"))
                                throw new SQLException(ten + " hiện đã hết món hoặc ngừng bán. Hãy làm mới giỏ hàng.");
                        }
                        if (gia.compareTo(h.giaHienThi) != 0)
                            throw new SQLException("Giá " + ten + " đã thay đổi. Hãy làm mới giỏ hàng.");
                        pCt.setString(1, h.maMon);
                        boolean coCongThuc = false;
                        try (ResultSet r = pCt.executeQuery()) {
                            while (r.next()) {
                                coCongThuc = true;
                                if (r.getBigDecimal("DinhLuong").signum() <= 0)
                                    throw new SQLException("Định lượng không hợp lệ");
                                BigDecimal can = r.getBigDecimal("DinhLuong")
                                        .multiply(BigDecimal.valueOf(h.soLuong));
                                canDung.merge(r.getString("MaNL"), can, BigDecimal::add);
                            }
                        }
                        if (!coCongThuc) throw new SQLException(ten + " chưa có công thức nguyên liệu");
                        tong = tong.add(gia.multiply(BigDecimal.valueOf(h.soLuong)));
                        ds.add(new DongDon(h.maMon, ten, h.soLuong, gia));
                    }
                }

                BigDecimal nhanThucTe = tienNhan == null ? tong : tienNhan;
                if (nhanThucTe.scale() > 2 || nhanThucTe.compareTo(tong) < 0
                        || nhanThucTe.compareTo(new BigDecimal("99999999999999.99")) > 0) {
                    throw new SQLException("Số tiền thanh toán không hợp lệ");
                }
                if ("CHUYEN_KHOAN".equals(method)
                        && (nhanThucTe.compareTo(tong) != 0 || maGiaoDich == null || maGiaoDich.trim().isEmpty())) {
                    throw new SQLException("Cần mã giao dịch và số tiền chuyển khoản khớp tổng đơn");
                }
                BigDecimal tienThua = nhanThucTe.subtract(tong);
                String maGD = maGiaoDich == null ? null : maGiaoDich.trim();

                try (PreparedStatement p = c.prepareStatement("SELECT SoLuongTon,TenNL FROM ql_kho WHERE MaNL=?")) {
                    for (Map.Entry<String, BigDecimal> e : canDung.entrySet()) {
                        p.setString(1, e.getKey());
                        try (ResultSet r = p.executeQuery()) {
                            if (!r.next()) throw new SQLException("Thiếu nguyên liệu: " + e.getKey());
                            if (r.getBigDecimal("SoLuongTon").compareTo(e.getValue()) < 0)
                                throw new SQLException("Kho không đủ " + r.getString("TenNL") + " cho đơn này");
                        }
                    }
                }

                int maHD;
                try (PreparedStatement p = c.prepareStatement(
                        "INSERT INTO hoa_don(NgayLap,TongTien,PhuongThuc,MaKH,HinhThuc,"
                        + "TrangThai,TrangThaiTT,TienNhan,TienThua,MaGiaoDich,NgayThanhToan,NguoiThu) "
                        + "VALUES (NOW(),?,?,(SELECT MaKH FROM khach_hang WHERE SDT=?),?,"
                        + "'CHO_CHE_BIEN','DA_THANH_TOAN',?,?,?,NOW(),?)",
                        Statement.RETURN_GENERATED_KEYS)) {
                    p.setBigDecimal(1, tong);
                    p.setString(2, method);
                    p.setString(3, (phone == null || phone.isEmpty()) ? null : phone);
                    p.setString(4, takeaway ? "MANG_DI" : "TAI_CHO");
                    p.setBigDecimal(5, nhanThucTe);
                    p.setBigDecimal(6, tienThua);
                    p.setString(7, (maGD == null || maGD.isEmpty()) ? null : maGD);
                    p.setString(8, actor);
                    p.executeUpdate();
                    try (ResultSet r = p.getGeneratedKeys()) {
                        if (!r.next()) throw new SQLException("Không tạo được mã hóa đơn");
                        maHD = r.getInt(1);
                    }
                }

                try (PreparedStatement why = c.prepareStatement("SET @kfc_reason=?")) {
                    why.setString(1, "Xuất kho đơn HD" + maHD);
                    why.execute();
                }
                try (PreparedStatement p = c.prepareStatement(
                        "UPDATE ql_kho SET SoLuongTon=SoLuongTon-? WHERE MaNL=? AND SoLuongTon>=?")) {
                    for (Map.Entry<String, BigDecimal> e : canDung.entrySet()) {
                        p.setBigDecimal(1, e.getValue());
                        p.setString(2, e.getKey());
                        p.setBigDecimal(3, e.getValue());
                        if (p.executeUpdate() != 1) throw new SQLException("Kho vừa thay đổi, vui lòng thử lại");
                    }
                }

                try (PreparedStatement p = c.prepareStatement(
                        "INSERT INTO chi_tiet_hoa_don(MaHD,MaMon,TenMon,SoLuong,DonGia) VALUES (?,?,?,?,?)")) {
                    for (DongDon h : ds) {
                        p.setInt(1, maHD); p.setString(2, h.ma); p.setString(3, h.ten);
                        p.setInt(4, h.soLuong); p.setBigDecimal(5, h.gia);
                        p.executeUpdate();
                    }
                }
                try (PreparedStatement p = c.prepareStatement(
                        "INSERT INTO chi_tiet_nguyen_lieu_hoa_don(MaHD,MaNL,SoLuong) VALUES(?,?,?)")) {
                    for (Map.Entry<String, BigDecimal> e : canDung.entrySet()) {
                        p.setInt(1, maHD);
                        p.setString(2, e.getKey());
                        p.setBigDecimal(3, e.getValue());
                        p.addBatch();
                    }
                    p.executeBatch();
                }
                KhoService.capNhatTrangThai(c);
                c.commit();
                return maHD;
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            }
        }
    }

    /** Giữ hóa đơn, hủy theo trạng thái và hoàn kho từ snapshot. */
    public void xoaHoaDon(int maHD, boolean hoanKho) throws SQLException {
        kfc.service.DonHangService.huy(maHD, hoanKho, false, "Hủy từ quản lý hóa đơn");
    }

    /** Tai tu DB, khong lay du lieu tu gio hang (de co the in lai hoa don). */
    public String noiDungHoaDon(int maHD) throws SQLException {
        DecimalFormat fmt = new DecimalFormat("#,##0.##");
        StringBuilder sb = new StringBuilder();
        try (Connection c = database.getConnection()) {
            try (PreparedStatement p = c.prepareStatement(
                    "SELECT MaHD,NgayLap,TongTien,TrangThai,TrangThaiTT,PhuongThuc,TienNhan,TienThua,MaGiaoDich "
                    + "FROM hoa_don WHERE MaHD=?")) {
                p.setInt(1, maHD);
                try (ResultSet r = p.executeQuery()) {
                    if (!r.next()) throw new SQLException("Không tìm thấy hóa đơn " + maHD);
                    Timestamp ngay = r.getTimestamp("NgayLap");
                    sb.append("             KFC - HOA DON\n");
                    sb.append("---------------------------------------------\n");
                    sb.append("Ma hoa don: HD").append(String.format("%06d", maHD)).append('\n');
                    sb.append("Trang thai: ").append(r.getString("TrangThai")).append(" / ").append(r.getString("TrangThaiTT")).append("\n");
                    sb.append("Thanh toan: ").append(r.getString("PhuongThuc")).append("\n");
                    BigDecimal tienNhan = r.getBigDecimal("TienNhan");
                    BigDecimal tienThua = r.getBigDecimal("TienThua");
                    String maGD = r.getString("MaGiaoDich");
                    if (tienNhan != null) {
                        sb.append("Tien nhan : ").append(fmt.format(tienNhan)).append(" d\n");
                        if (tienThua != null && tienThua.signum() > 0) {
                            sb.append("Tien thua : ").append(fmt.format(tienThua)).append(" d\n");
                        }
                    }
                    if (maGD != null && !maGD.trim().isEmpty()) {
                        sb.append("Ma GD     : ").append(maGD).append("\n");
                    }
                    sb.append("Thoi gian : ").append(ngay.toLocalDateTime().format(
                            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss"))).append('\n');
                    sb.append("---------------------------------------------\n");
                    sb.append("Mon an  |  So luong  |  Don gia  |  Thanh tien\n");
                }
            }
            try (PreparedStatement p = c.prepareStatement(
                    "SELECT COALESCE(c.TenMon,m.TenMon),c.SoLuong,c.DonGia,c.ThanhTien "
                    + "FROM chi_tiet_hoa_don c LEFT JOIN monan m ON c.MaMon=m.MaMon "
                    + "WHERE c.MaHD=? ORDER BY c.MaMon")) {
                p.setInt(1, maHD);
                try (ResultSet r = p.executeQuery()) {
                    while (r.next()) {
                        sb.append(r.getString(1)).append('\n');
                        sb.append("   ").append(r.getInt(2)).append(" x ")
                          .append(fmt.format(r.getBigDecimal(3))).append(" = ")
                          .append(fmt.format(r.getBigDecimal(4))).append(" d\n");
                    }
                }
            }
            try (PreparedStatement p = c.prepareStatement("SELECT TongTien FROM hoa_don WHERE MaHD=?")) {
                p.setInt(1, maHD);
                try (ResultSet r = p.executeQuery()) {
                    r.next();
                    sb.append("---------------------------------------------\n");
                    sb.append("TONG TIEN: ").append(fmt.format(r.getBigDecimal(1))).append(" d\n");
                    sb.append("Cam on quy khach!\n");
                }
            }
        }
        return sb.toString();
    }
}