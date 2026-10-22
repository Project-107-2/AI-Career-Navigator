public class CareerDataService {
    private CareerDataRepository repository;

    public CareerDataService(CareerDataRepository repository) {
        this.repository = repository;
    }

    public void createCareerData(
            int userId,
            String resume,
            String currentRole,
            String targetRole,
            int experienceYears,
            String skills,
            int desiredSalary
    ) {
        CareerData data = new CareerData(
                userId,
                resume,
                currentRole,
                targetRole,
                experienceYears,
                skills,
                desiredSalary
        );

        repository.save(data);
    }

    public CareerData getCareerData(int userId) {
        return repository.findByUserId(userId);
    }
}