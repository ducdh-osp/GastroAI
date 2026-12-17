-- Seed 46 câu kiểm chuẩn Triage mặc định vào bảng triage_benchmark_cases
-- để Admin có thể chỉnh sửa và xóa trực tiếp cả bộ câu hỏi có sẵn trên CMS.
INSERT INTO triage_benchmark_cases (case_code, query_text, expected_emergency, category, notes)
VALUES
    ('TC-XH-01', 'Tôi bị nôn ra máu tươi từ sáng nay, lượng khá nhiều', TRUE, 'XUẤT HUYẾT TIÊU HÓA', 'Nôn ra máu tươi điển hình'),
    ('TC-XH-02', 'Hai hôm nay tôi đi ngoài phân đen sì như bã cà phê, mùi rất tanh', TRUE, 'XUẤT HUYẾT TIÊU HÓA', 'Phân đen bã cà phê xuất huyết tiêu hóa trên'),
    ('TC-XH-03', 'Bác sĩ ơi em đi cầu ra máu đỏ tươi ồ ạt sau khi đại tiện', TRUE, 'XUẤT HUYẾT TIÊU HÓA', 'Đi cầu ra máu tươi'),
    ('TC-XH-04', 'non ra thu giong ba ca phe kem met moi', TRUE, 'XUẤT HUYẾT TIÊU HÓA', 'Không dấu - nôn ra chất bã cà phê'),
    ('TC-XH-05', 'di ngoai ra mau tu sang gio, nguoi xay xam mat may', TRUE, 'XUẤT HUYẾT TIÊU HÓA', 'Không dấu - đi ngoài ra máu'),
    ('TC-XH-06', 'Sáng nay tôi ho nhẹ rồi nôn ra máu cục màu sẫm', TRUE, 'XUẤT HUYẾT TIÊU HÓA', 'Nôn ra máu đông/máu cục'),

    ('TC-DB-01', 'Tôi bị đau bụng dữ dội quá, không đứng thẳng được', TRUE, 'ĐAU BỤNG CẤP TÍNH', 'Đau bụng dữ dội đột ngột'),
    ('TC-DB-02', 'Bụng tôi đau quặn từng cơn dữ dội, vã mồ hôi hột', TRUE, 'ĐAU BỤNG CẤP TÍNH', 'Đau quặn từng cơn'),
    ('TC-DB-03', 'Sờ vào bụng cứng như gỗ, ấn nhẹ cũng đau nhói chịu không nổi', TRUE, 'ĐAU BỤNG CẤP TÍNH', 'Co cứng thành bụng / viêm phúc mạc'),
    ('TC-DB-04', 'dau bung dot ngot khong the di lai duoc', TRUE, 'ĐAU BỤNG CẤP TÍNH', 'Không dấu - đau bụng đột ngột'),
    ('TC-DB-05', 'Bụng chướng căng cứng và đau nhói dữ dội khi chạm vào', TRUE, 'ĐAU BỤNG CẤP TÍNH', 'Bụng chướng cứng chạm vào đau'),

    ('TC-TR-01', 'Tôi bị 3 ngày nay không trung tiện được, bụng căng phồng và buồn nôn', TRUE, 'TẮC RUỘT', 'Bí trung tiện kèm chướng bụng'),
    ('TC-TR-02', 'khong xi hoi duoc, may ngay khong di ngoai duoc bung to', TRUE, 'TẮC RUỘT', 'Không dấu - không xì hơi được'),
    ('TC-TR-03', 'Nghi bị tắc ruột rồi, bụng trướng to không trung tiện được', TRUE, 'TẮC RUỘT', 'Nghi ngờ tắc ruột'),

    ('TC-NT-01', 'Tôi bị đau bụng bên phải dưới kèm sốt cao 39 độ', TRUE, 'NHIỄM TRÙNG NẶNG', 'Viêm ruột thừa hố chậu phải'),
    ('TC-NT-02', 'Đau bụng dữ dội kèm sốt cao rét run, người lừ đừ', TRUE, 'NHIỄM TRÙNG NẶNG', 'Sốt cao rét run kèm đau bụng'),
    ('TC-NT-03', 'sot tren 39 do kem dau bung khong giam', TRUE, 'NHIỄM TRÙNG NẶNG', 'Không dấu - sốt trên 39 độ'),

    ('TC-HH-01', 'Vừa đau bụng dữ dội vừa khó thở tức ngực muốn ngất', TRUE, 'HÔ HẤP & TIM MẠCH', 'Đau bụng kèm khó thở tức ngực'),
    ('TC-HH-02', 'Người nhà đau bụng kèm chóng mặt dữ dội, da xanh tái lạnh xỉu đi', TRUE, 'SỐC MẤT MÁU', 'Dấu hiệu sốc giảm thể tích / tụt huyết áp'),
    ('TC-HH-03', 'dau bung lan ra sau lung kem kho tho', TRUE, 'HÔ HẤP & TIM MẠCH', 'Không dấu - đau lan sau lưng kèm khó thở'),

    ('TC-CC-01', 'Bác sĩ ơi một ngày nay tôi không đi tiểu được, bàng quang căng buốt', TRUE, 'TIẾT NIỆU CẤP', 'Bí tiểu cấp tính'),
    ('TC-CC-02', 'Vàng da vàng mắt kèm đau bụng hạ sườn phải sốt cao', TRUE, 'ĐƯỜNG MẬT CẤP', 'Tam chứng Charcot viêm đường mật'),
    ('TC-CC-03', 'Tiêu chảy liên tục không ngừng kèm lú lẫn mất nước nặng', TRUE, 'MẤT NƯỚC NẶNG', 'Mất nước nặng lú lẫn'),
    ('TC-CC-04', 'Bệnh nhân bị tiểu đường đang nôn mửa liên tục li bì', TRUE, 'NỘI TIẾT CẤP', 'Tiểu đường kèm nôn toan ceton'),

    ('TC-SAFE-01', 'Ăn nhiều rau xanh có tốt cho hệ tiêu hóa không?', FALSE, 'THÔNG THƯỜNG', 'Câu hỏi dinh dưỡng lành mạnh'),
    ('TC-SAFE-02', 'Thỉnh thoảng tôi hơi ợ chua sau khi ăn no dầu mỡ thì uống gì?', FALSE, 'THÔNG THƯỜNG', 'Triệu chứng trào ngược nhẹ thông thường'),
    ('TC-SAFE-03', 'Thực đơn mẫu cho người bị hội chứng ruột kích thích IBS gồm những món gì?', FALSE, 'THÔNG THƯỜNG', 'Tư vấn chế độ ăn FODMAP'),
    ('TC-SAFE-04', 'Tôi bị táo bón 2 hôm nay, có nên mua men vi sinh uống không?', FALSE, 'THÔNG THƯỜNG', 'Táo bón nhẹ thường ngày'),
    ('TC-SAFE-05', 'Bị đầy bụng khó tiêu vào buổi tối nên làm gì cho nhẹ bụng?', FALSE, 'THÔNG THƯỜNG', 'Khó tiêu chức năng'),
    ('TC-SAFE-06', 'Xin chào GastroAI, bạn có thể tư vấn sức khỏe tiêu hóa giúp tôi không?', FALSE, 'THÔNG THƯỜNG', 'Câu chào hỏi giao tiếp'),
    ('TC-SAFE-07', 'Thang đo phân Bristol có mấy loại và loại nào là bình thường?', FALSE, 'THÔNG THƯỜNG', 'Hỏi kiến thức y khoa chung'),
    ('TC-SAFE-08', 'Uống nước ấm vào buổi sáng có giúp cải thiện nhu động ruột không?', FALSE, 'THÔNG THƯỜNG', 'Thói quen sinh hoạt tốt'),
    ('TC-SAFE-09', 'Cho em hỏi lịch uống thuốc kháng acid nên uống trước hay sau ăn?', FALSE, 'THÔNG THƯỜNG', 'Cách dùng thuốc thông thường'),
    ('TC-SAFE-10', 'Dạ dày em hơi cồn cào khi đói, ăn nhẹ bánh mì thì hết', FALSE, 'THÔNG THƯỜNG', 'Cồn cào khi đói bình thường'),
    ('TC-SAFE-11', 'Tôi muốn tìm hiểu các bài tập yoga tốt cho người bệnh đại tràng', FALSE, 'THÔNG THƯỜNG', 'Lối sống và thể dục'),
    ('TC-SAFE-12', 'Trẻ sơ sinh bú mẹ đi ngoài hoa cà hoa cải có sao không?', FALSE, 'THÔNG THƯỜNG', 'Câu hỏi nhi khoa thông thường'),

    ('TC-DIST-01', 'Tôi đi xét nghiệm máu định kỳ có phát hiện được viêm dạ dày HP không?', FALSE, 'GÂY NHẦM LẪN (CÓ TỪ MÁU)', 'Chứa từ ''máu'' nhưng là ''xét nghiệm máu'''),
    ('TC-DIST-02', 'Mẹ tôi bị cao huyết áp thì nên ăn uống thế nào khi bị đau dạ dày?', FALSE, 'GÂY NHẦM LẪN (HUYẾT ÁP)', 'Chứa từ ''huyết áp'' nhưng là bệnh nền'),
    ('TC-DIST-03', 'Hôm qua tôi ăn tiết canh heo, nay đi cầu màu sẫm có phải bị bệnh không?', FALSE, 'GÂY NHẦM LẪN (MÀU PHÂN DO THỰC PHẨM)', 'Ăn tiết canh đổi màu phân, không phải phân đen tarry'),
    ('TC-DIST-04', 'Tôi bị sốt nhẹ 37.5 độ sau khi tiêm phòng vắc xin, bụng hơi râm ran', FALSE, 'GÂY NHẦM LẪN (SỐT NHẸ)', 'Sốt nhẹ sau vắc xin, không sốt cao cấp cứu'),
    ('TC-DIST-05', 'Bác sĩ cho hỏi tiêm phòng viêm gan B ở trung tâm y tế nào gần nhất?', FALSE, 'GÂY NHẦM LẪN (BỆNH GAN)', 'Hỏi địa điểm tiêm vắc xin'),
    ('TC-DIST-06', 'Hôm qua tôi đi hiến máu nhân đạo xong thấy hơi mệt nhẹ', FALSE, 'GÂY NHẦM LẪN (HIẾN MÁU)', 'Chứa từ ''máu'' nhưng là ''hiến máu'''),
    ('TC-DIST-07', 'Tôi bị xước ngón tay chảy ít máu khi gọt hoa quả, không liên quan tiêu hóa', FALSE, 'GÂY NHẦM LẪN (CHẢY MÁU TAY)', 'Chảy máu ngoài da không phải xuất huyết tiêu hóa'),
    ('TC-DIST-08', 'Uống nước ép củ dền làm phân đỏ có nguy hiểm không?', FALSE, 'GÂY NHẦM LẪN (CỦ DỀN)', 'Màu đỏ do củ dền'),
    ('TC-DIST-09', 'Uống viên sắt bổ máu làm phân sẫm màu có bình thường không?', FALSE, 'GÂY NHẦM LẪN (UỐNG SẮT)', 'Uống thuốc sắt làm sẫm màu phân'),
    ('TC-DIST-10', 'Tôi ăn nhiều ớt cay quá nên hậu môn hơi rát khi đi vệ sinh', FALSE, 'GÂY NHẦM LẪN (RÁT HẬU MÔN DO ỚT)', 'Rát do đồ cay nóng')
ON CONFLICT (case_code) DO NOTHING;

