import java.util.ArrayList;

public class CareerDataRepository {
    private ArrayList<CareerData> dataList = new ArrayList<>();

    public void save(CareerData data) {
        dataList.add(data);
    }

    public CareerData findByUserId(int userId) {
        for (int i = 0; i < dataList.size(); i++) {
            CareerData data = dataList.get(i);

            if (data.getUserId() == userId) {
                return data;
            }
        }

        return null;
    }
}