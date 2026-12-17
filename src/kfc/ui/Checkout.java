package kfc.ui;

import javax.swing.*;
import java.awt.*;
import java.math.BigDecimal;
import java.text.DecimalFormat;

public final class Checkout {
    public static final class Request {
        public final String method, phone, maGiaoDich;
        public final boolean takeaway;
        public final BigDecimal tienNhan;

        Request(String method, String phone, boolean takeaway, BigDecimal tienNhan, String maGiaoDich) {
            this.method = method;
            this.phone = phone;
            this.takeaway = takeaway;
            this.tienNhan = tienNhan;
            this.maGiaoDich = maGiaoDich;
        }
    }

    public static Request ask(Component parent, BigDecimal total) {
        DecimalFormat fmt = new DecimalFormat("#,##0.##");
        JComboBox<String> pay = new JComboBox<>(new String[]{"Tiền mặt", "Chuyển khoản"});
        JComboBox<String> mode = new JComboBox<>(new String[]{"Tại chỗ", "Mang đi"});
        JTextField phone = new JTextField(14);
        JTextField txtTienNhan = new JTextField(total.toPlainString(), 14);
        JTextField txtMaGD = new JTextField(14);
        JLabel lblTienThua = new JLabel("Tiền thừa: 0 đ");

        JLabel lblTienNhan = new JLabel("Tiền khách đưa (đ):");
        JLabel lblMaGD = new JLabel("Mã giao dịch chuyển khoản:");
        lblMaGD.setVisible(false);
        txtMaGD.setVisible(false);

        Runnable updateChange = () -> {
            if (pay.getSelectedIndex() == 0) {
                try {
                    BigDecimal nhan = new BigDecimal(txtTienNhan.getText().trim());
                    BigDecimal thua = nhan.subtract(total);
                    lblTienThua.setText(thua.signum() >= 0
                            ? "Tiền thừa: " + fmt.format(thua) + " đ"
                            : "Chưa đủ tiền (thiếu " + fmt.format(thua.abs()) + " đ)");
                } catch (NumberFormatException ex) {
                    lblTienThua.setText("Tiền thừa: —");
                }
            } else {
                lblTienThua.setText("Thanh toán đúng: " + fmt.format(total) + " đ");
            }
        };

        pay.addActionListener(e -> {
            boolean cash = pay.getSelectedIndex() == 0;
            lblTienNhan.setVisible(cash);
            txtTienNhan.setVisible(cash);
            lblMaGD.setVisible(!cash);
            txtMaGD.setVisible(!cash);
            if (!cash) {
                txtTienNhan.setText(total.toPlainString());
            }
            updateChange.run();
        });

        txtTienNhan.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            public void insertUpdate(javax.swing.event.DocumentEvent e) { updateChange.run(); }
            public void removeUpdate(javax.swing.event.DocumentEvent e) { updateChange.run(); }
            public void changedUpdate(javax.swing.event.DocumentEvent e) { updateChange.run(); }
        });

        JPanel p = new JPanel(new GridLayout(0, 1, 4, 4));
        JLabel lblTotal = new JLabel("Tổng tiền cần thanh toán: " + fmt.format(total) + " đ");
        lblTotal.setFont(new Font("Segoe UI", Font.BOLD, 14));
        p.add(lblTotal);
        p.add(new JLabel("Phương thức thanh toán:"));
        p.add(pay);
        p.add(lblTienNhan);
        p.add(txtTienNhan);
        p.add(lblMaGD);
        p.add(txtMaGD);
        p.add(lblTienThua);
        p.add(new JLabel("Hình thức nhận món:"));
        p.add(mode);
        p.add(new JLabel("SĐT thành viên (nếu có):"));
        p.add(phone);

        while (JOptionPane.showConfirmDialog(parent, p, "Thanh toán tại quầy",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION) {
            String sdt = phone.getText().trim();
            if (!sdt.isEmpty() && !sdt.matches("0[0-9]{9}")) {
                JOptionPane.showMessageDialog(parent, "SĐT không hợp lệ (phải bắt đầu bằng 0 và đủ 10 số)");
                continue;
            }
            if (pay.getSelectedIndex() == 0) {
                try {
                    BigDecimal nhan = new BigDecimal(txtTienNhan.getText().trim());
                    if (nhan.scale() > 2 || nhan.compareTo(total) < 0
                            || nhan.compareTo(new BigDecimal("99999999999999.99")) > 0) {
                        JOptionPane.showMessageDialog(parent, "Số tiền khách đưa phải lớn hơn hoặc bằng tổng tiền!");
                        continue;
                    }
                    return new Request("TIEN_MAT", sdt, mode.getSelectedIndex() == 1, nhan, null);
                } catch (NumberFormatException ex) {
                    JOptionPane.showMessageDialog(parent, "Số tiền khách đưa không hợp lệ!");
                }
            } else {
                String maGD = txtMaGD.getText().trim();
                if (maGD.isEmpty()) {
                    JOptionPane.showMessageDialog(parent, "Vui lòng nhập mã giao dịch chuyển khoản!");
                    continue;
                }
                return new Request("CHUYEN_KHOAN", sdt, mode.getSelectedIndex() == 1, total, maGD);
            }
        }
        return null;
    }
}