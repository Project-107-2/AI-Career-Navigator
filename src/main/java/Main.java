public class Main {
    public static void main(String[] args) {
        CareerDataRepository repository = new CareerDataRepository();

        CareerDataService service = new CareerDataService(repository);

        service.createCareerData(
                1,
                "Junior Java developer, работал над учебными проектами",
                "Junior Java Developer",
                "Middle Java Developer",
                1,
                "Java, SQL, Git",
                150000
        );

        CareerData careerData = service.getCareerData(1);

        if (careerData != null) {
            System.out.println("Резюме: " + careerData.getResume());
            System.out.println("Текущая роль: " + careerData.getCurrentRole());
            System.out.println("Целевая роль: " + careerData.getTargetRole());
            System.out.println("Опыт: " + careerData.getExperienceYears());
            System.out.println("Навыки: " + careerData.getSkills());
            System.out.println("Желаемая зарплата: " + careerData.getDesiredSalary());
        }
    }
}